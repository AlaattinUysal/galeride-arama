"""Yol 2: örnek fotoğrafla kişisel kavram ekleme - yöntem ve eşik seçimi (benzetim, Rapor 1.1.3).

Telefonda: kullanıcı k örnek fotoğraf seçer; kavram, bu fotoğrafların SAKLI vektörlerinden hesaplanır (model yok).
Burada bu durum Places365 doğrulama kümesiyle benzetilir: hedef sahne sınıfı = kişisel kavram ("evimin bahçesi"),
ona en çok benzeyen 2 sınıf = karışabilecek "kardeş" kavramlar (ör. sahil / kıyı). Her denemede ~1000 fotoğraflık
sanal bir galeri kurulur: hedeften 20, her kardeşten 20, geri kalanı rastgele sınıflardan.

Karşılaştırılan yöntemler (hepsi yalnızca iç çarpım ve ortalama):
  ortalama : kavram vektörü = örneklerin ortalaması (prototip)
  en_yakin : skor = en benzer örneğe benzerlik
  merkezli : kavram vektörü = örnek ortalaması - galeri ortalaması (galeriye özgü ortak bileşen atılır)
Eşik: galeri içi z = (skor - galeri ortalaması) / galeri std'si >= T  (sözlük kavramlarındaki kalibrasyonun aynısı).
Ekler:
  +kardeş   : kullanıcı kardeş kavramları da tanımladıysa fotoğraf yalnızca en yakın kavrama verilir (fark >= m)
  +geri bildirim: kullanıcı ilk gösterilen 20 sonuçtaki yanlışları "bu değil" diye işaretler; işaretlenenler
              sonuçtan çıkar ve kavram vektörü düzeltilir: v = ort(olumlu) - b * ort(olumsuz)  (Rocchio)
T, m ve b dev sınıflarında F0.5 ile seçilir; sonuçlar test sınıflarında verilir.
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/kisisel_kavram.py
"""
import hashlib
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np

from ortak import KOK

K_LISTESI = [3, 5, 10]
N_HEDEF, N_KARDES, N_KARDES_SINIF, N_GALERI = 20, 20, 2, 1000
T_IZGARA = np.round(np.arange(0.5, 6.01, 0.25), 2)
M_IZGARA = [0.0, 0.01, 0.02, 0.03]
B_IZGARA = [0.0, 0.25, 0.5, 1.0]
GOZDEN_GECIRILEN = 20  # kullanıcının geri bildirim için baktığı ilk sonuç sayısı
DENEME = 2  # sınıf başına deneme
ONBELLEK = {}
MEVCUT_PAY = 0.6  # galerinin kavram eklenirken var olan kısmı; kalanı sonradan eklenen fotoğraflar


def normal(v):
    return v / np.linalg.norm(v, axis=-1, keepdims=True)


def yukle():
    d = KOK / "data" / "places365"
    tur = {int(n): ad[3:] for ad, n in (s.split() for s in (d / "categories_places365.txt").read_text().splitlines())}
    etiket = dict(s.split() for s in (d / "places365_val.txt").read_text().splitlines())
    p = np.load(KOK / "models" / "places_val_vektorleri.npz")
    y = np.array([int(etiket[a]) for a in p["adlar"]])
    return p["vektorler"].astype(np.float32), y, tur


def bolum(ad):
    return "dev" if int(hashlib.md5(ad.encode()).hexdigest(), 16) % 2 == 0 else "test"


def denemeler(V, y, siniflar, kardes, k, rng):
    """Her deneme: örnekler, mevcut galeri, sonradan eklenen fotoğraflar (etiketleriyle), kardeşlerin örnekleri."""
    hepsi = np.arange(len(y))
    sinif_idx = {c: np.where(y == c)[0] for c in np.unique(y)}
    out = []
    for c in siniflar:
        for _ in range(DENEME):
            hc = rng.permutation(sinif_idx[c])
            ornek, hedef = hc[:k], hc[k:k + N_HEDEF]
            kardes_ornek, kardes_gal = [], []
            for s in kardes[c]:
                hs = rng.permutation(sinif_idx[s])
                kardes_ornek.append(hs[:k]); kardes_gal.append(hs[k:k + N_KARDES])
            yasak = set(kardes[c]) | {c}
            diger = rng.choice(hepsi[~np.isin(y, list(yasak))], N_GALERI - N_HEDEF - N_KARDES * len(kardes[c]),
                               replace=False)
            galeri = rng.permutation(np.concatenate([hedef, *kardes_gal, diger]))
            n = int(len(galeri) * MEVCUT_PAY)
            mevcut, yeni = galeri[:n], galeri[n:]
            out.append(dict(ornek=ornek, kardes=kardes_ornek, mevcut=mevcut, y_mevcut=np.isin(mevcut, hedef),
                            yeni=yeni, y_yeni=np.isin(yeni, hedef)))
    return out


def prototip(V, ornek, mevcut, yontem, olumsuz=None, b=0.0):
    """Kavram vektörü (en_yakin için örnek matrisi). Yalnızca saklı vektörlerle ortalama/fark."""
    E = V[ornek]
    if yontem == "en_yakin":
        return E
    p = E.mean(0)
    if yontem == "merkezli":
        p = p - V[mevcut].mean(0)
    if olumsuz is not None and len(olumsuz) and b > 0:
        p = p - b * V[olumsuz].mean(0)
    return normal(p)


def skorla(V, p, idx, yontem):
    s = V[idx] @ p.T
    return s.max(1) if yontem == "en_yakin" else s


def onbellek(anahtar, f):
    if anahtar not in ONBELLEK:
        ONBELLEK[anahtar] = f()
    return ONBELLEK[anahtar]


def tahmin(V, d, yontem, T, m=None, b=None):
    """Sonradan eklenen fotoğraflar için tahmin. z istatistiği mevcut galeriden (telefondaki gibi).
    m: kardeş farkı (None = kardeş yok); b: geri bildirim (None = yok)."""
    key = id(d)
    p0 = onbellek((key, yontem, "p0"), lambda: prototip(V, d["ornek"], d["mevcut"], yontem))
    rak_m = rak_y = None
    if m is not None:
        rp = [onbellek((key, yontem, "kp", i), lambda i=i: prototip(V, ko, d["mevcut"], yontem))
              for i, ko in enumerate(d["kardes"])]
        rak_m = onbellek((key, yontem, "rm"), lambda: np.max([skorla(V, r, d["mevcut"], yontem) for r in rp], 0))
        rak_y = onbellek((key, yontem, "ry"), lambda: np.max([skorla(V, r, d["yeni"], yontem) for r in rp], 0))

    def kume(p, idx, rak, sm):
        s = skorla(V, p, idx, yontem)
        z = (s - sm.mean()) / sm.std()
        P = z >= T
        if rak is not None:
            P &= (s - rak) >= m
        return P, s

    sm0 = onbellek((key, yontem, "sm0"), lambda: skorla(V, p0, d["mevcut"], yontem))
    if b is None:
        return kume(p0, d["yeni"], rak_y, sm0)[0]
    # geri bildirim: kullanıcı mevcut galerideki ilk 20 sonuca bakar, yanlışları "bu değil" diye işaretler
    Pm, s = kume(p0, d["mevcut"], rak_m, sm0)
    sira = np.where(Pm)[0][np.argsort(-s[Pm])][:GOZDEN_GECIRILEN]
    yanlis = d["mevcut"][sira[~d["y_mevcut"][sira]]]
    if len(yanlis) == 0 or b == 0:
        return kume(p0, d["yeni"], rak_y, sm0)[0]
    p1 = prototip(V, d["ornek"], d["mevcut"], yontem, yanlis, b)
    if yontem == "en_yakin":  # en yakın örnekte olumsuzlar ayrı ceza olarak
        s = skorla(V, p1, d["yeni"], yontem) - b * (V[d["yeni"]] @ V[yanlis].T).max(1)
        sm = skorla(V, p1, d["mevcut"], yontem) - b * (V[d["mevcut"]] @ V[yanlis].T).max(1)
        P = (s - sm.mean()) / sm.std() >= T
        return P & ((s - rak_y) >= m) if rak_y is not None else P
    return kume(p1, d["yeni"], rak_y, skorla(V, p1, d["mevcut"], yontem))[0]


def olc(V, ds, yontem, T, m=None, b=None):
    tp = fp = fn = 0
    for d in ds:
        P = tahmin(V, d, yontem, T, m, b)
        tp += int((P & d["y_yeni"]).sum()); fp += int((P & ~d["y_yeni"]).sum()); fn += int((~P & d["y_yeni"]).sum())
    p = tp / max(tp + fp, 1); r = tp / max(tp + fn, 1)
    f = 1.25 * p * r / max(0.25 * p + r, 1e-9)
    return p, r, f, fp / len(ds), tp / len(ds)


def sec(V, ds, yontem, kardesli, geri):
    en = None
    for T in T_IZGARA:
        for m in (M_IZGARA if kardesli else [None]):
            for b in (B_IZGARA if geri else [None]):
                f = olc(V, ds, yontem, T, m, b)[2]
                if en is None or f > en[0]:
                    en = (f, T, m, b)
    return en[1:]


def satir(out, k, ad, T, m, b, r):
    p, rr, f, fpk, tpk = r
    out.append(f"{k:3d} {ad:30s} {T:5.2f} {'' if m is None else m:>5} {'' if b is None else b:>5} | "
               f"{p:8.3f} {rr:10.3f} {f:6.3f} {fpk:13.2f} {tpk:12.2f}")


def main():
    V, y, tur = yukle()
    rng = np.random.default_rng(0)
    siniflar = np.unique(y)
    # kardeşler: sınıf ortalamaları en yakın 2 sınıf (karışmaya en yatkın)
    C = normal(np.stack([V[y == c].mean(0) for c in siniflar]))
    S = C @ C.T
    np.fill_diagonal(S, -1)
    kardes = {c: list(siniflar[np.argsort(-S[i])[:N_KARDES_SINIF]]) for i, c in enumerate(siniflar)}
    dev = [c for c in siniflar if bolum(tur[c]) == "dev"]
    test = [c for c in siniflar if bolum(tur[c]) == "test"]

    out = [f"Kişisel kavram benzetimi (Places365 doğrulama, {len(dev)} dev / {len(test)} test sınıfı, "
           f"galeri {N_GALERI}: hedef {N_HEDEF}, {N_KARDES_SINIF} kardeş x {N_KARDES}, sınıf başına {DENEME} deneme)",
           "Örnek kardeşler: " + "; ".join(f"{tur[c]} ~ {', '.join(tur[s] for s in kardes[c])}"
                                            for c in [c for c in siniflar if tur[c] in
                                                      ("beach", "kitchen", "bedroom", "forest_path", "street", "playground")]),
           ""]
    out.append(f"{'k':>3s} {'yöntem':30s} {'T':>5s} {'m':>5s} {'b':>5s} | {'kesinlik':>8s} {'duyarlılık':>10s} "
               f"{'F0.5':>6s} {'yanlış/kavram':>13s} {'doğru/kavram':>12s}")
    for k in K_LISTESI:
        dd = denemeler(V, y, dev, kardes, k, rng)
        dt = denemeler(V, y, test, kardes, k, rng)
        en_iyi = None
        for yontem in ["ortalama", "en_yakin", "merkezli"]:
            T, m, b = sec(V, dd, yontem, False, False)
            fd = olc(V, dd, yontem, T)[2]
            if en_iyi is None or fd > en_iyi[0]:
                en_iyi = (fd, yontem)
            satir(out, k, yontem, T, m, b, olc(V, dt, yontem, T))
        yontem = en_iyi[1]
        for kardesli, geri, ad in [(True, False, " +kardeş"), (True, True, " +kardeş +geri b.")]:
            T, m, b = sec(V, dd, yontem, kardesli, geri)
            satir(out, k, yontem + ad, T, m, b, olc(V, dt, yontem, T, m, b))
        print("\n".join(out[-5:]), flush=True)
        out.append("")
    metin = "\n".join(out)
    (KOK / "sonuclar" / "kisisel_kavram.txt").write_text(metin, encoding="utf-8")
    print(metin)


if __name__ == "__main__":
    main()
