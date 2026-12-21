"""Yol 2 iyileştirmesi: kişisel kavramda duyarlılığı kesinliği düşürmeden artırmak (Rapor 1.1.3).

Taban (uygulamadaki): merkezli prototip, galeri içi z >= 3.0, kardeş farkı 0.03.
Denenen iki yöntem (ikisinde de aramada model yok):
  çift kanıt   : örneklerin ortak SÖZLÜK etiketleri bulunur (ör. Karabas -> köpek, siyah). Fotoğraf ya z >= 3.0 ile
                 ya da daha düşük bir z (Tl) + bu ortak etiketlerin hepsini taşıyarak kavrama girer. Görsel benzerlik
                 ile anlamsal tutarlılık birbirini doğrular.
  sınıflandırıcı: kavram kaydedilirken telefonda doğrusal (lojistik) sınıflandırıcı eğitilir: olumlu = örnekler,
                 olumsuz = galerinin geri kalanı; başlangıç = merkezli prototip. Aramada tek iç çarpım.
Seçim ölçütü (dev): kesinlik >= tabanın dev kesinliği olacak şekilde en yüksek duyarlılık.
Ölçüm: Places365 benzetimi (test sınıfları, sonradan eklenen fotoğraflar) + emülatör galerisi (300, Flickr açıklamaları).
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/kisisel_kavram_iyilestirme.py
"""
import os
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np
import pandas as pd

import kisisel_kavram as kk
from esik_secimi import rakip_farki
from etiket_kaynaklari import flickr_aciklamalar
from ortak import KOK

T_TABAN, M_KARDES = 3.0, 0.03
TL_IZGARA = [1.0, 1.5, 2.0, 2.5]
ORAN_IZGARA = [1.0, 0.67]
LR_C = [0.01, 0.1]          # L2 düzenlileştirme (prototipe yakın kal)
LR_T = [2.0, 2.5, 3.0, 3.5]
OLCEK = 10.0                # kosinüs skorları küçük; lojistikte sıcaklık
EMU_KAVRAM = {"siyah köpek": r"\bblack dogs?\b", "bisiklet": r"\b(bike|bicycle|bmx)", "kar": r"\bsnow",
              "sahil": r"\bbeach", "kaykay": r"skateboard", "su kenarı": r"\b(lake|river)\b",
              "futbol": r"\b(football|soccer)\b", "dağ": r"\bmountain", "kırmızı giysi": r"\bred (shirt|jacket|coat)",
              "çim": r"\bgrass"}


def sozluk_etiketleri(V):
    """Telefondaki kural: kavrama özel eşik + rakip grubu (sorgudan bağımsız) -> fotoğraf x kavram bool."""
    kv = np.load(KOK / "models" / "kavram_vektorleri_v1_ogrenilmis.npz")
    e = pd.read_csv(KOK / "sonuclar" / "esikler_v1.csv", keep_default_na=False)
    g = float((KOK / "sonuclar" / "esik_secimi_ozet.txt").read_text(encoding="utf-8").split("rakip farkı G=")[1].split(",")[0])
    S = V @ kv["vektorler"].T
    Z = (S - e["merkez"].to_numpy()) / e["olcek"].to_numpy()
    return (Z >= e["minZ"].to_numpy()) & (S >= e["minScore"].to_numpy()) & (rakip_farki(S, kv["gruplar"]) <= g + 1e-9)


def ortak_etiket(D, ornek, oran):
    return np.where(D[ornek].mean(0) >= oran - 1e-9)[0]


def lojistik(V, ornek, negatif, p0, C, adim=300, oran=0.05):
    """Dengeli ağırlıklı lojistik regresyon, w0 = prototip etrafında L2. Telefonda aynısı Kotlin'de."""
    X = np.vstack([V[ornek], V[negatif]]) * OLCEK
    y = np.r_[np.ones(len(ornek)), np.zeros(len(negatif))]
    w_ = np.r_[np.full(len(ornek), 0.5 / len(ornek)), np.full(len(negatif), 0.5 / len(negatif))]
    w, b = p0.copy(), 0.0
    for _ in range(adim):
        p = 1 / (1 + np.exp(-(X @ w + b)))
        r = w_ * (p - y)
        w -= oran * (X.T @ r + C * (w - p0))
        b -= oran * r.sum()
    return w


def degerlendir(P, y):
    tp = int((P & y).sum()); fp = int((P & ~y).sum()); fn = int((~P & y).sum())
    return np.array([tp, fp, fn])


def oranlar(s, n):
    tp, fp, fn = s
    p = tp / max(tp + fp, 1); r = tp / max(tp + fn, 1)
    return p, r, tp / n, fp / n


# ---------- Places benzetimi ----------
def places_tahmin(V, D, d, yontem, par):
    ornek, mevcut, yeni = d["ornek"], d["mevcut"], d["yeni"]
    center = V[mevcut].mean(0)
    p0 = kk.normal(V[ornek].mean(0) - center)
    kardes_p = [kk.normal(V[ko].mean(0) - center) for ko in d["kardes"]]
    rak = np.max([V[yeni] @ kp for kp in kardes_p], axis=0)
    s_m, s_y = V[mevcut] @ p0, V[yeni] @ p0
    z = (s_y - s_m.mean()) / s_m.std()
    kardes_ok = (s_y - rak) >= M_KARDES
    if yontem == "taban":
        return (z >= T_TABAN) & kardes_ok
    if yontem == "çift kanıt":
        tl, oran = par
        ort = ortak_etiket(D, ornek, oran)
        tutarli = D[yeni][:, ort].all(1) if len(ort) else np.zeros(len(yeni), bool)
        return ((z >= T_TABAN) | ((z >= tl) & tutarli)) & kardes_ok
    C, T = par
    neg = np.setdiff1d(mevcut, ornek)
    w = lojistik(V, ornek, neg, p0 * OLCEK, C) / OLCEK
    sm, sy = V[mevcut] @ w, V[yeni] @ w
    return ((sy - sm.mean()) / sm.std() >= T) & kardes_ok


def places_olc(V, D, ds, yontem, par):
    s = np.zeros(3, int)
    for d in ds:
        s += degerlendir(places_tahmin(V, D, d, yontem, par), d["y_yeni"])
    return s


def sec(olcum, izgara, p_taban):
    """Kesinlik >= taban kesinliği koşuluyla en yüksek duyarlılık; yoksa en yüksek kesinlik."""
    en = None
    for par in izgara:
        p, r, _, _ = oranlar(olcum(par), 1)
        anahtar = (p >= p_taban - 1e-9, r if p >= p_taban - 1e-9 else p)
        if en is None or anahtar > en[0]:
            en = (anahtar, par)
    return en[1]


def main():
    out = []
    # Places
    V, y, tur = kk.yukle()
    D = sozluk_etiketleri(V)
    rng = np.random.default_rng(0)
    siniflar = np.unique(y)
    C_ = kk.normal(np.stack([V[y == c].mean(0) for c in siniflar]))
    S_ = C_ @ C_.T
    np.fill_diagonal(S_, -1)
    kardes = {c: list(siniflar[np.argsort(-S_[i])[:kk.N_KARDES_SINIF]]) for i, c in enumerate(siniflar)}
    dev = [c for c in siniflar if kk.bolum(tur[c]) == "dev"]
    test = [c for c in siniflar if kk.bolum(tur[c]) == "test"]
    out.append("Places365 benzetimi (test sınıfları, yalnızca sonradan eklenen fotoğraflarda; kardeş kuralı hepsinde açık)")
    out.append(f"{'k':>3s} {'yöntem':16s} {'parametre':>14s} | {'kesinlik':>8s} {'duyarlılık':>10s} {'doğru/kavram':>12s} {'yanlış/kavram':>13s}")
    secilen = {}
    for k in [3, 5]:
        dd = kk.denemeler(V, y, dev, kardes, k, rng)
        dt = kk.denemeler(V, y, test, kardes, k, rng)
        p_taban = oranlar(places_olc(V, D, dd, "taban", None), 1)[0]
        satirlar = [("taban", None)]
        satirlar.append(("çift kanıt", sec(lambda par: places_olc(V, D, dd, "çift kanıt", par),
                                           [(t, o) for t in TL_IZGARA for o in ORAN_IZGARA], p_taban)))
        satirlar.append(("sınıflandırıcı", sec(lambda par: places_olc(V, D, dd, "sınıflandırıcı", par),
                                               [(c, t) for c in LR_C for t in LR_T], p_taban)))
        for yontem, par in satirlar:
            p, r, tpk, fpk = oranlar(places_olc(V, D, dt, yontem, par), len(dt))
            out.append(f"{k:3d} {yontem:16s} {str(par or ''):>14s} | {p:8.3f} {r:10.3f} {tpk:12.2f} {fpk:13.2f}")
            secilen[(k, yontem)] = par
        print("\n".join(out[-3:]), flush=True)
    out.append("")

    # Emülatör galerisi
    f = np.load(KOK / "models" / "flickr8k_vektorleri.npz")
    emu = set(os.listdir(KOK / "data" / "emulator_300"))
    sec_ = np.array([a in emu for a in f["adlar"]])
    ad, Ve = f["adlar"][sec_], f["vektorler"][sec_]
    De = sozluk_etiketleri(Ve)
    cap = flickr_aciklamalar(KOK / "data" / "flickr8k" / "Flickr8k.token.txt")
    center = Ve.mean(0)
    out.append(f"Emülatör galerisi ({len(ad)} fotoğraf, {len(EMU_KAVRAM)} kavram x 20 deneme; etiket: >= 2 açıklamada geçiyor)")
    out.append(f"{'k':>3s} {'yöntem':16s} {'parametre':>14s} | {'kesinlik':>8s} {'duyarlılık':>10s} {'doğru/kavram':>12s} {'yanlış/kavram':>13s}")
    rng = np.random.default_rng(1)
    for k in [3, 5]:
        toplam = {}
        n = 0
        for kad, rx in EMU_KAVRAM.items():
            yy = np.array([sum(bool(re.search(rx, c.lower())) for c in cap[a]) >= 2 for a in ad])
            pos = np.where(yy)[0]
            if len(pos) < k + 3:
                continue
            for _ in range(20):
                ornek = rng.choice(pos, k, replace=False)
                hedef = np.setdiff1d(np.arange(len(ad)), ornek)
                p0 = kk.normal(Ve[ornek].mean(0) - center)
                s = Ve @ p0
                z = ((s - s.mean()) / s.std())[hedef]
                n += 1
                for yontem in ["taban", "çift kanıt", "sınıflandırıcı"]:
                    par = secilen[(k, yontem)]
                    if yontem == "taban":
                        P = z >= T_TABAN
                    elif yontem == "çift kanıt":
                        ort = ortak_etiket(De, ornek, par[1])
                        tut = De[hedef][:, ort].all(1) if len(ort) else np.zeros(len(hedef), bool)
                        P = (z >= T_TABAN) | ((z >= par[0]) & tut)
                    else:
                        w = lojistik(Ve, ornek, hedef, p0 * OLCEK, par[0]) / OLCEK
                        sw = Ve @ w
                        P = ((sw - sw.mean()) / sw.std())[hedef] >= par[1]
                    toplam[yontem] = toplam.get(yontem, np.zeros(3, int)) + degerlendir(P, yy[hedef])
        for yontem, s in toplam.items():
            p, r, tpk, fpk = oranlar(s, n)
            out.append(f"{k:3d} {yontem:16s} {str(secilen[(k, yontem)] or ''):>14s} | {p:8.3f} {r:10.3f} {tpk:12.2f} {fpk:13.2f}")
    metin = "\n".join(out)
    (KOK / "sonuclar" / "kisisel_kavram_iyilestirme.txt").write_text(metin, encoding="utf-8")
    print(metin)


if __name__ == "__main__":
    main()
