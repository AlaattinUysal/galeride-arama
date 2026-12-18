"""Etiketleme eşiklerini seçer ve yöntemleri karşılaştırır (Rapor 1.1.3).

Zayıf etiket: Flickr8k'de bir fotoğrafın 5 İngilizce açıklamasından birinde kavramın anahtar kelimesi
geçiyorsa fotoğraf o kavram için "pozitif" sayılır. (Açıklamalar her nesneyi anmadığı için kesinlik
olduğundan düşük ölçülür; karşılaştırma için yeterlidir.)

Karşılaştırılan yöntemler:
  A) Ham skor, tek global eşik             : skor >= t
  B) Kavram bazında kalibrasyon             : z >= T
  C) Kalibrasyon + kategori içi karşılaştırma: z >= T ve (kategorideki en iyi skor - skor) <= G
  D) Softmax (CLIP sıfır-atış sınıflandırma) : p(kavram | foto) >= q, p = softmax(100 * skor) tüm kavramlar üzerinde
  E) Softmax + kalibrasyon                   : p >= q ve z >= T

Eşikler doğrulama (dev) kümesinde seçilir, sonuç test kümesinde raporlanır.
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/esik_analizi.py
"""
import re
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np
import pandas as pd

from ortak import KOK

ANAHTAR = {
    "köpek": ["dog", "dogs", "puppy", "puppies"],
    "kedi": ["cat", "cats", "kitten"],
    "kuş": ["bird", "birds"],
    "at": ["horse", "horses"],
    "inek": ["cow", "cows", "cattle"],
    "koyun": ["sheep"],
    "bebek": ["baby", "babies", "infant"],
    "çocuk": ["child", "children", "kid", "kids", "toddler", "little boy", "little girl", "young boy", "young girl"],
    "kalabalık": ["crowd"],
    "gelin": ["bride"],
    "deniz": ["ocean", "sea"],
    "sahil": ["beach", "shore"],
    "dağ": ["mountain", "mountains"],
    "orman": ["forest", "woods"],
    "göl": ["lake"],
    "nehir": ["river", "stream", "creek"],
    "şelale": ["waterfall"],
    "kar": ["snow", "snowy"],
    "çiçek": ["flower", "flowers"],
    "ağaç": ["tree", "trees"],
    "gece": ["night"],
    "gün batımı": ["sunset"],
    "şehir": ["city"],
    "sokak": ["street", "sidewalk"],
    "köprü": ["bridge"],
    "bina": ["building", "buildings"],
    "park": ["park"],
    "araba": ["car", "cars"],
    "otobüs": ["bus"],
    "tren": ["train"],
    "tekne": ["boat", "boats", "canoe", "kayak"],
    "bisiklet": ["bicycle", "bicycles", "bike", "bikes", "cyclist"],
    "motosiklet": ["motorcycle", "motorbike", "dirt bike"],
    "futbol maçı": ["soccer", "football"],
    "konser": ["concert"],
    "gözlük": ["glasses", "sunglasses"],
    "çanta": ["bag", "backpack", "purse"],
}


def zayif_etiketler(adlar, kokler, token_dosyasi):
    aciklama = defaultdict(list)
    for satir in Path(token_dosyasi).read_text(encoding="utf-8").splitlines():
        if "\t" in satir:
            a, m = satir.split("\t", 1)
            aciklama[a.split("#")[0]].append(m.lower())
    desen = {k: re.compile(r"\b(" + "|".join(map(re.escape, v)) + r")\b") for k, v in ANAHTAR.items()}
    Y = np.zeros((len(adlar), len(kokler)), dtype=bool)
    for j, kok in enumerate(kokler):
        if kok in desen:
            Y[:, j] = [any(desen[kok].search(c) for c in aciklama[a]) for a in adlar]
    return Y


def f1_makro(P, Y, sutunlar):
    sonuc = []
    for j in sutunlar:
        tp = (P[:, j] & Y[:, j]).sum()
        p = tp / max(P[:, j].sum(), 1)
        r = tp / max(Y[:, j].sum(), 1)
        sonuc.append((p, r, 0.0 if p + r == 0 else 2 * p * r / (p + r)))
    a = np.array(sonuc)
    return a[:, 0].mean(), a[:, 1].mean(), a[:, 2].mean()


def ortalama_kesinlik(skor, y):
    sira = np.argsort(-skor)
    y = y[sira]
    if y.sum() == 0:
        return np.nan
    isabet = np.cumsum(y)
    return float((isabet[y] / (np.nonzero(y)[0] + 1)).mean())


def main():
    k = np.load(KOK / "models" / "kavram_vektorleri_v0.npz")
    kokler, kategoriler, K = list(k["kokler"]), np.array(k["kategoriler"]), k["vektorler"]
    r = np.load(KOK / "models" / "flickr8k_vektorleri.npz")
    adlar, G = r["adlar"], r["vektorler"]
    d = KOK / "data" / "flickr8k"
    bolum = {b: {s.strip() for s in (d / f"Flickr_8k.{b}Images.txt").read_text().splitlines() if s.strip()}
             for b in ("train", "dev", "test")}

    S = G @ K.T
    egitim = np.array([a in bolum["train"] for a in adlar])
    mu, sd = S[egitim].mean(0), S[egitim].std(0)
    Z = (S - mu) / sd
    kat_en_iyi = np.zeros_like(S)
    for kat in np.unique(kategoriler):
        m = kategoriler == kat
        kat_en_iyi[:, m] = S[:, m].max(1, keepdims=True)
    FARK = kat_en_iyi - S
    L = 100.0 * S
    PR = np.exp(L - L.max(1, keepdims=True))
    PR /= PR.sum(1, keepdims=True)

    Y = zayif_etiketler(adlar, kokler, d / "Flickr8k.token.txt")

    def kume(b):
        return np.array([a in bolum[b] for a in adlar])

    dev, test = kume("dev"), kume("test")
    sutunlar = [j for j, kk in enumerate(kokler) if kk in ANAHTAR and Y[dev, j].sum() >= 5 and Y[test, j].sum() >= 5]
    print(f"Değerlendirilen kavram: {len(sutunlar)} -> {[kokler[j] for j in sutunlar]}")

    satirlar = []
    for t in np.arange(0.14, 0.30, 0.01):
        satirlar.append(("A ham skor", f"t={t:.2f}", *f1_makro(S[dev] >= t, Y[dev], sutunlar), t, None, None, None))
    for q in [0.005, 0.01, 0.02, 0.03, 0.05, 0.08, 0.1, 0.15, 0.2, 0.3]:
        satirlar.append(("D softmax", f"q={q:.3f}", *f1_makro(PR[dev] >= q, Y[dev], sutunlar), None, None, None, q))
        for T in [1.0, 1.5, 2.0, 2.5]:
            P = (PR[dev] >= q) & (Z[dev] >= T)
            satirlar.append(("E softmax+kalibrasyon", f"q={q:.3f} T={T:.1f}", *f1_makro(P, Y[dev], sutunlar), None, T, None, q))
    for T in np.arange(1.0, 5.01, 0.25):
        satirlar.append(("B kalibrasyon", f"T={T:.2f}", *f1_makro(Z[dev] >= T, Y[dev], sutunlar), None, T, None, None))
        for g in [0.0, 0.01, 0.02, 0.03, 0.05, 0.08]:
            P = (Z[dev] >= T) & (FARK[dev] <= g + 1e-9)
            satirlar.append(("C kalibrasyon+kategori", f"T={T:.2f} G={g:.2f}", *f1_makro(P, Y[dev], sutunlar), None, T, g, None))
    df = pd.DataFrame(satirlar, columns=["yontem", "parametre", "kesinlik", "duyarlilik", "f1", "esik_t", "esik_z", "esik_g", "esik_q"])
    cikti = KOK / "sonuclar"
    cikti.mkdir(exist_ok=True)
    df.to_csv(cikti / "esik_analizi_dev.csv", index=False)

    print("\nDoğrulama kümesinde her yöntemin en iyi ayarı (makro F1):")
    en_iyi = df.loc[df.groupby("yontem")["f1"].idxmax()]
    print(en_iyi[["yontem", "parametre", "kesinlik", "duyarlilik", "f1"]].to_string(index=False))

    print("\nTest kümesinde (eşikler dev'de seçildi):")
    for _, s in en_iyi.iterrows():
        y = s["yontem"][0]
        if y == "A":
            P = S[test] >= s["esik_t"]
        elif y == "B":
            P = Z[test] >= s["esik_z"]
        elif y == "C":
            P = (Z[test] >= s["esik_z"]) & (FARK[test] <= s["esik_g"] + 1e-9)
        elif y == "D":
            P = PR[test] >= s["esik_q"]
        else:
            P = (PR[test] >= s["esik_q"]) & (Z[test] >= s["esik_z"])
        p, rr, f = f1_makro(P, Y[test], sutunlar)
        print(f"  {s['yontem']:24s} {s['parametre']:16s} kesinlik {p:.3f}  duyarlılık {rr:.3f}  F1 {f:.3f}")

    ap = [ortalama_kesinlik(Z[test][:, j], Y[test][:, j]) for j in sutunlar]
    print(f"\nSıralama kalitesi (test, z'ye göre): mAP = {np.nanmean(ap):.3f}")
    for j, a in sorted(zip(sutunlar, ap), key=lambda x: -x[1]):
        print(f"  {kokler[j]:12s} AP {a:.3f}  (pozitif {Y[test][:, j].sum()})")


if __name__ == "__main__":
    main()
