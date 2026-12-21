"""Yol 2 iyileştirmesi (2): kullanıcı onayıyla örnek büyütme (A) ve "kısmen" bandı (B) (Rapor 1.1.3).

A) Onay turları: kavram 3 örnekle başlar. Her turda uygulama, henüz sorulmamış ve z >= 2.0 olan en benzer
   8 fotoğrafı "Bunlar da X mi?" diye sorar. Benzetimdeki kullanıcı doğru cevap verir (gerçek etiket):
   "evet" -> örnek olur, "hayır" -> reddedilir (sonuçlardan çıkar). Kavram vektörü her turdan sonra yeniden
   hesaplanır (merkezli prototip, telefondakiyle aynı; aramada model yok).
   Değişken: +olumsuz rakip = reddedilen fotoğrafların merkezli ortalaması bir "rakip" gibi kullanılır;
   fotoğraf kavrama ancak kavrama rakipten daha yakınsa girer (kardeş kuralının aynısı, fark >= 0).
B) Kısmen bandı: tam sonuç z >= 3.0; 2.0 <= z < 3.0 olanlar "kısmen eşleşenler" bölümünde gösterilir.
   Bandın isabeti ayrıca verilir (tam bölüm değişmez).
Ölçüm iki yerde:
  sonradan eklenen : kavram kurulduktan SONRA galeriye giren fotoğraflar (genelleme; sorulmadılar)
  kullanıcının gördüğü: kavram kurulurken var olan galeride sonuç listesi (onaylananlar dahil, ilk örnekler hariç)
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/kisisel_kavram_onay.py
"""
import os
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np

import kisisel_kavram as kk
from etiket_kaynaklari import flickr_aciklamalar
from kisisel_kavram_iyilestirme import EMU_KAVRAM
from ortak import KOK

T_TAM, T_KISMEN, M_KARDES = 3.0, 2.0, 0.03
SORU_TUR = 8
TURLAR = [0, 1, 2, 3, 5]
K = 3


def onay_turlari(V, ornek, mevcut, y_mevcut, kardes_p_fn, tur):
    """tur kez soru sorar; (olumlu, reddedilen, sorulan sayısı) döner."""
    olumlu = list(ornek)
    red = []
    sorulan = set(ornek.tolist())
    center = V[mevcut].mean(0)
    hedef_idx = {int(g): bool(t) for g, t in zip(mevcut, y_mevcut)}
    n_soru = 0
    for _ in range(tur):
        p = kk.normal(V[olumlu].mean(0) - center)
        s = V[mevcut] @ p
        z = (s - s.mean()) / s.std()
        aday = [int(mevcut[i]) for i in np.argsort(-z) if z[i] >= T_KISMEN and int(mevcut[i]) not in sorulan]
        aday = aday[:SORU_TUR]
        if not aday:
            break
        for a in aday:
            sorulan.add(a)
            n_soru += 1
            (olumlu if hedef_idx[a] else red).append(a)
    return np.array(olumlu), np.array(red, dtype=int), n_soru


def sonuc(V, olumlu, red, mevcut, idx, kardes_rak, olumsuz_rakip):
    """idx fotoğrafları için (tam, kısmen) bool dizileri; z istatistiği mevcut galeriden."""
    center = V[mevcut].mean(0)
    p = kk.normal(V[olumlu].mean(0) - center)
    sm = V[mevcut] @ p
    s = V[idx] @ p
    z = (s - sm.mean()) / sm.std()
    ok = np.ones(len(idx), bool)
    if kardes_rak is not None:
        ok &= (s - kardes_rak) >= M_KARDES
    if olumsuz_rakip and len(red) >= 2:
        r = kk.normal(V[red].mean(0) - center)
        ok &= s >= V[idx] @ r
    tam = (z >= T_TAM) & ok
    kismen = (z >= T_KISMEN) & (z < T_TAM) & ok
    return tam, kismen


class Toplam:
    def __init__(self):
        self.d = {}

    def ekle(self, anahtar, P, y):
        a = self.d.setdefault(anahtar, np.zeros(3, int))
        a += [int((P & y).sum()), int((P & ~y).sum()), int((~P & y).sum())]

    def metin(self, anahtar, n):
        tp, fp, fn = self.d[anahtar]
        p = tp / max(tp + fp, 1); r = tp / max(tp + fn, 1)
        return f"{p:8.3f} {r:10.3f} {tp / n:7.2f} {fp / n:7.2f}"


def calistir(V, denemeler, kardes_fn):
    """denemeler: dict(ornek, mevcut, y_mevcut, yeni, y_yeni, kardes?) listesi."""
    T = Toplam()
    soru = {t: [0, 0] for t in TURLAR}
    for d in denemeler:
        center = V[d["mevcut"]].mean(0)
        kardes_p = kardes_fn(d, center)
        for tur in TURLAR:
            olumlu, red, n_soru = onay_turlari(V, d["ornek"], d["mevcut"], d["y_mevcut"], None, tur)
            soru[tur][0] += n_soru
            soru[tur][1] += len(olumlu) - len(d["ornek"])
            for orak in [False, True]:
                if tur == 0 and orak:
                    continue
                # sonradan eklenen
                rak = np.max([V[d["yeni"]] @ kp for kp in kardes_p], 0) if kardes_p else None
                tam, kis = sonuc(V, olumlu, red, d["mevcut"], d["yeni"], rak, orak)
                T.ekle(("yeni", tur, orak, "tam"), tam, d["y_yeni"])
                T.ekle(("yeni", tur, orak, "kısmen"), kis, d["y_yeni"])
                T.ekle(("yeni", tur, orak, "tam+kısmen"), tam | kis, d["y_yeni"])
                # kullanıcının gördüğü (mevcut galeri, ilk örnekler hariç)
                gor = np.setdiff1d(d["mevcut"], d["ornek"])
                yg = np.isin(gor, d["mevcut"][d["y_mevcut"]])
                rak = np.max([V[gor] @ kp for kp in kardes_p], 0) if kardes_p else None
                tam, kis = sonuc(V, olumlu, red, d["mevcut"], gor, rak, orak)
                onayli = np.isin(gor, olumlu)
                reddedilen = np.isin(gor, red)
                tam = (tam | onayli) & ~reddedilen
                kis = kis & ~tam & ~reddedilen
                T.ekle(("gör", tur, orak, "tam"), tam, yg)
                T.ekle(("gör", tur, orak, "kısmen"), kis, yg)
    return T, soru


def tablo(out, T, soru, n):
    out.append(f"{'tur':>3s} {'soru':>5s} {'evet':>5s} {'olumsuz rakip':>13s} {'bölüm':>10s} | "
               f"{'sonradan eklenen: kesinlik duyarlılık doğru yanlış':>50s} | {'kullanıcının gördüğü: kesinlik duyarlılık doğru yanlış'}")
    for tur in TURLAR:
        for orak in ([False] if tur == 0 else [False, True]):
            for bolum in ["tam", "kısmen", "tam+kısmen"]:
                gor = T.metin(("gör", tur, orak, bolum), n) if ("gör", tur, orak, bolum) in T.d else ""
                out.append(f"{tur:3d} {soru[tur][0] / n:5.1f} {soru[tur][1] / n:5.1f} {'evet' if orak else 'hayır':>13s} "
                           f"{bolum:>10s} | {T.metin(('yeni', tur, orak, bolum), n):>50s} | {gor}")
        out.append("")


def main():
    out = [__doc__.split("Kullanım")[0].strip(), ""]
    # Places
    V, y, tur = kk.yukle()
    rng = np.random.default_rng(0)
    siniflar = np.unique(y)
    C_ = kk.normal(np.stack([V[y == c].mean(0) for c in siniflar]))
    S_ = C_ @ C_.T
    np.fill_diagonal(S_, -1)
    kardes = {c: list(siniflar[np.argsort(-S_[i])[:kk.N_KARDES_SINIF]]) for i, c in enumerate(siniflar)}
    test = [c for c in siniflar if kk.bolum(tur[c]) == "test"]
    dt = kk.denemeler(V, y, test, kardes, K, rng)
    T, soru = calistir(V, dt, lambda d, c: [kk.normal(V[ko].mean(0) - c) for ko in d["kardes"]])
    out.append(f"Places365 benzetimi: {len(dt)} deneme (test sınıfları), galeri 1000 (600 mevcut + 400 sonradan), "
               f"hedef 20 + 2 kardeş x 20, {K} örnekle başlangıç; değerler kavram başına ortalama")
    tablo(out, T, soru, len(dt))
    print("\n".join(out), flush=True)

    # Emülatör galerisi
    f = np.load(KOK / "models" / "flickr8k_vektorleri.npz")
    emu = set(os.listdir(KOK / "data" / "emulator_300"))
    sec_ = np.array([a in emu for a in f["adlar"]])
    ad, Ve = f["adlar"][sec_], f["vektorler"][sec_].astype(np.float32)
    cap = flickr_aciklamalar(KOK / "data" / "flickr8k" / "Flickr8k.token.txt")
    rng = np.random.default_rng(1)
    ds = []
    for kad, rx in EMU_KAVRAM.items():
        yy = np.array([sum(bool(re.search(rx, c.lower())) for c in cap[a]) >= 2 for a in ad])
        for _ in range(20):
            perm = rng.permutation(len(ad))
            n = int(len(ad) * kk.MEVCUT_PAY)
            mevcut, yeni = perm[:n], perm[n:]
            pos = mevcut[yy[mevcut]]
            if len(pos) < K + 2:
                continue
            ornek = rng.choice(pos, K, replace=False)
            ds.append(dict(ornek=ornek, mevcut=mevcut, y_mevcut=yy[mevcut], yeni=yeni, y_yeni=yy[yeni]))
    T, soru = calistir(Ve, ds, lambda d, c: [])
    out.append(f"Emülatör galerisi: {len(ds)} deneme ({len(EMU_KAVRAM)} kavram), galeri 300 (180 mevcut + 120 sonradan), "
               f"kardeş yok, {K} örnekle başlangıç")
    tablo(out, T, soru, len(ds))
    metin = "\n".join(out)
    (KOK / "sonuclar" / "kisisel_kavram_onay.txt").write_text(metin, encoding="utf-8")
    print(metin)


if __name__ == "__main__":
    main()
