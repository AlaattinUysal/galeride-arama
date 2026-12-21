"""Bağlam destekli eşik: çok terimli sorguda kıl payı kalan terimin gevşetilmesi (Rapor 1.1.3).

Sorun: "karda köpek" sorgusunda köpek kesin bulunmuş ama kar z=2.7 ile ham skor eşiğinin (0.20) hemen altında
kaldığı için fotoğraf "kısmen eşleşen"e düşüyor.
Kural: n terimli sorguda (n >= 2) fotoğraf n-1 terimi normal eşikle geçiyorsa, kalan tek terim için eşikler
d kadar gevşetilir (z >= minZ - d  ve  skor >= minScore - d * ölçek; yani iki koşul da z biriminde d kadar).
Rakip kuralı gevşetilmez. Tek terimli sorgular hiç değişmez.

Ölçüm: etiketlerde birlikte geçen kavram çiftleri ve üçlüleri sorgu olarak üretilir; dev'de d seçilir,
test ve emülatör kümesinde doğrulanır. Ölçüt: eklenen kesin sonuçların kesinliği >= şimdiki kesin sonuç kesinliği
(yani toplam kesinlik düşmez).
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/baglam_esigi.py
"""
import itertools
import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np
import pandas as pd

import etiket_kaynaklari as ek
from esik_secimi import yukle, birlestir
from ortak import KOK

D_IZGARA = [0.0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.75, 1.0, 1.5]
MIN_CIFT, MIN_UCLU = 15, 8  # dev'de bu kadar birlikte-olumlu örneği olan çift/üçlü sorgu olur


def hazirla(V, K, e, gruplar, g):
    S = V @ K.T
    mu, sd = e["merkez"].to_numpy(), e["olcek"].to_numpy()
    Z = (S - mu) / sd
    return dict(S=S, Z=Z, sd=sd, tz=e["minZ"].to_numpy(), ts=e["minScore"].to_numpy(), gruplar=gruplar, g=g)


def rakip_gecer(X, j, sorgu):
    gr = X["gruplar"]
    if not gr[j]:
        return np.ones(len(X["S"]), bool)
    rk = [r for r in np.where(gr == gr[j])[0] if r != j and r not in sorgu]
    if not rk:
        return np.ones(len(X["S"]), bool)
    return X["S"][:, rk].max(1) - X["S"][:, j] <= X["g"] + 1e-9


def esik_gecer(X, j, d):
    return (X["Z"][:, j] >= X["tz"][j] - d) & (X["S"][:, j] >= X["ts"][j] - d * X["sd"][j])


def sorgular_uret(Y, M, n_kavram):
    ortak = (Y & M).astype(np.int32)
    C = ortak.T @ ortak
    cift = [(a, b) for a in range(n_kavram) for b in range(a + 1, n_kavram) if C[a, b] >= MIN_CIFT]
    sik = sorted({x for c in cift for x in c})
    uclu = []
    for a, b, c in itertools.combinations(sik, 3):
        if C[a, b] >= MIN_CIFT and C[a, c] >= MIN_CIFT and C[b, c] >= MIN_CIFT:
            if (ortak[:, a] & ortak[:, b] & ortak[:, c]).sum() >= MIN_UCLU:
                uclu.append((a, b, c))
    return cift, uclu


def olc(X, Y, M, sorgular):
    """d başına: kesin sonuç tp/fp (toplam), eklenenler tp/fp, sorgu başına kesinlik ortalaması."""
    sonuc = {d: dict(tp=0, fp=0, ek_tp=0, ek_fp=0, pos=0) for d in D_IZGARA}
    for q in sorgular:
        q = list(q)
        gecerli = np.all(M[:, q], axis=1)
        if not gecerli.any():
            continue
        y = np.all(Y[:, q], axis=1)[gecerli]
        rak = {j: rakip_gecer(X, j, set(q))[gecerli] for j in q}
        normal = np.array([esik_gecer(X, j, 0.0)[gecerli] & rak[j] for j in q])  # terim x fotoğraf
        n_gecen = normal.sum(0)
        tam0 = n_gecen == len(q)
        for d in D_IZGARA:
            gevsek = np.array([esik_gecer(X, j, d)[gecerli] & rak[j] for j in q])
            # n-1 terim normal geçmiş, kalan terim gevşek geçiyor
            eksik_gevsek = ((~normal) & gevsek).sum(0) >= 1
            tam = tam0 | ((n_gecen == len(q) - 1) & eksik_gevsek)
            r = sonuc[d]
            r["tp"] += int((tam & y).sum()); r["fp"] += int((tam & ~y).sum()); r["pos"] += int(y.sum())
            yeni = tam & ~tam0
            r["ek_tp"] += int((yeni & y).sum()); r["ek_fp"] += int((yeni & ~y).sum())
    return sonuc


def yazdir(baslik, sonuc, out):
    out.append(baslik)
    out.append(f"  {'d':>5s} {'kesin':>6s} {'doğru':>6s} {'yanlış':>6s} {'kesinlik':>8s} {'duyarlılık':>10s} | "
               f"{'eklenen doğru':>13s} {'eklenen yanlış':>14s} {'eklenen kes.':>12s}")
    for d, r in sonuc.items():
        n = r["tp"] + r["fp"]
        ek_n = r["ek_tp"] + r["ek_fp"]
        out.append(f"  {d:5.2f} {n:6d} {r['tp']:6d} {r['fp']:6d} {r['tp'] / max(n, 1):8.3f} "
                   f"{r['tp'] / max(r['pos'], 1):10.3f} | {r['ek_tp']:13d} {r['ek_fp']:14d} "
                   f"{(r['ek_tp'] / ek_n if ek_n else float('nan')):12.3f}")
    out.append("")


def main():
    kv = np.load(KOK / "models" / "kavram_vektorleri_v1_ogrenilmis.npz")
    kokler, gruplar, K = list(kv["kokler"]), kv["gruplar"], kv["vektorler"]
    e = pd.read_csv(KOK / "sonuclar" / "esikler_v1.csv", keep_default_na=False)
    assert list(e["kok"]) == kokler, "eşik dosyası ile vektör dosyası sırası farklı"
    ozet = (KOK / "sonuclar" / "esik_secimi_ozet.txt").read_text(encoding="utf-8")
    g = float(ozet.split("rakip farkı G=")[1].split(",")[0])

    kaynaklar, _ = yukle(kokler)
    out = [f"Bağlam destekli eşik ölçümü | {len(kokler)} kavram, G={g}", ""]
    Vd, Yd, Md = birlestir(kaynaklar, "dev")
    cift, uclu = sorgular_uret(Yd, Md, len(kokler))
    out.append(f"Sorgular (dev'deki birlikte-olumlu sayısına göre): {len(cift)} çift (>= {MIN_CIFT}), "
               f"{len(uclu)} üçlü (>= {MIN_UCLU})")
    out.append("Örnek çiftler: " + ", ".join(f"{kokler[a]}+{kokler[b]}" for a, b in cift[:25]))
    out.append("Örnek üçlüler: " + ", ".join("+".join(kokler[x] for x in u) for u in uclu[:15]))
    out.append("")

    for b in ["dev", "test"]:
        V, Y, M = (Vd, Yd, Md) if b == "dev" else birlestir(kaynaklar, b)
        X = hazirla(V, K, e, gruplar, g)
        yazdir(f"[{b}] çiftler", olc(X, Y, M, cift), out)
        yazdir(f"[{b}] üçlüler", olc(X, Y, M, uclu), out)

    # Emülatördeki 300 fotoğraf (Flickr açıklamaları, zayıf etiket)
    f = np.load(KOK / "models" / "flickr8k_vektorleri.npz")
    emu = set(os.listdir(KOK / "data" / "emulator_300"))
    sec = np.array([a in emu for a in f["adlar"]])
    adlar = f["adlar"][sec]
    Y, M = ek.zayif(adlar, ek.flickr_aciklamalar(KOK / "data" / "flickr8k" / "Flickr8k.token.txt"), kokler)
    X = hazirla(f["vektorler"][sec], K, e, gruplar, g)
    yazdir(f"[emülatör {len(adlar)}] çiftler", olc(X, Y, M, cift), out)
    yazdir(f"[emülatör {len(adlar)}] üçlüler", olc(X, Y, M, uclu), out)

    metin = "\n".join(out)
    (KOK / "sonuclar" / "baglam_esigi.txt").write_text(metin, encoding="utf-8")
    print(metin)


if __name__ == "__main__":
    main()
