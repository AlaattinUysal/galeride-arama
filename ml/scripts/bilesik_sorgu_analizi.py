"""Çok kavramlı (VE) sorgularda kategori içi karşılaştırma kuralının etkisi (Rapor 1.1.3).

Sorun: "sahilde gün batımı" gibi aynı kategoriden iki kavram isteyen sorgularda, kategori içi kural
bir fotoğrafa kategoriden tek kavram bıraktığı için hiçbir fotoğraf iki etiketi birden alamıyordu.

Karşılaştırılan kurallar (her kavram için z >= T zaten aranır):
  S1 şimdiki      : fark = kategorideki en iyi skor - skor <= G
  S2 farksız      : kategori kuralı yok
  S3 sorgu-duyarlı: rakip = kategorideki en iyi skor, AMA sorguda birlikte istenen kavramlar rakip sayılmaz

Zayıf etiket: Flickr8k açıklamalarında iki kavramın anahtar kelimelerinin birlikte geçmesi.
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/bilesik_sorgu_analizi.py
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np

from esik_analizi import zayif_etiketler
from ortak import KOK

T, G = 2.0, 0.01
CIFTLER = [
    ("sahil", "gün batımı"), ("deniz", "gün batımı"), ("köpek", "kar"), ("köpek", "sahil"),
    ("çocuk", "sahil"), ("köpek", "deniz"), ("çocuk", "kar"), ("kar", "dağ"), ("sahil", "deniz"),
    ("köpek", "nehir"), ("bisiklet", "sokak"), ("çocuk", "park"),
]
# Tekli sorgularda S3 = S1 olmalı (kardeş karışıklığı korunur); kontrol için:
TEKLER = ["köpek", "sahil", "gün batımı", "kar", "deniz"]


def main():
    k = np.load(KOK / "models" / "kavram_vektorleri_v0.npz")
    kokler, kat, K = list(k["kokler"]), np.array(k["kategoriler"]), k["vektorler"]
    r = np.load(KOK / "models" / "flickr8k_vektorleri.npz")
    adlar, V = r["adlar"], r["vektorler"]
    d = KOK / "data" / "flickr8k"
    egitim = {s.strip() for s in (d / "Flickr_8k.trainImages.txt").read_text().splitlines() if s.strip()}
    deg = {s.strip() for s in (d / "Flickr_8k.devImages.txt").read_text().splitlines() if s.strip()} | \
          {s.strip() for s in (d / "Flickr_8k.testImages.txt").read_text().splitlines() if s.strip()}

    S = V @ K.T
    m = np.array([a in egitim for a in adlar])
    Z = (S - S[m].mean(0)) / S[m].std(0)
    ev = np.array([a in deg for a in adlar])  # dev+test: 2000 fotoğraf (eşikler eğitimde değil)
    S, Z, adlar = S[ev], Z[ev], adlar[ev]
    Y = zayif_etiketler(adlar, kokler, d / "Flickr8k.token.txt")

    def gecer(j, sorgu, kural):
        ok = Z[:, j] >= T
        if kural == "S2":
            return ok
        rakip = (kat == kat[j])
        if kural == "S3":
            rakip &= ~np.isin(np.arange(len(kokler)), sorgu)
        rakip[j] = True
        fark = S[:, rakip].max(1) - S[:, j]
        return ok & (fark <= G + 1e-9)

    def olc(sorgu_kokleri, kural):
        js = [kokler.index(x) for x in sorgu_kokleri]
        P = np.all([gecer(j, js, kural) for j in js], axis=0)
        y = np.all([Y[:, j] for j in js], axis=0)
        tp = (P & y).sum()
        return P.sum(), y.sum(), tp

    print(f"T={T}, G={G}; değerlendirme: Flickr8k dev+test ({ev.sum()} fotoğraf)\n")
    print(f"{'sorgu':24s} {'pozitif':>7s} | " + " | ".join(f"{k:^22s}" for k in ["S1 şimdiki", "S2 farksız", "S3 sorgu-duyarlı"]))
    print(f"{'':24s} {'':>7s} | " + " | ".join(f"{'sonuç  kes.  duy.':^22s}" for _ in range(3)))
    top = {k: [0, 0, 0] for k in ["S1", "S2", "S3"]}
    for q in [[a, b] for a, b in CIFTLER] + [[t] for t in TEKLER]:
        hucre = []
        for kural in ["S1", "S2", "S3"]:
            n, pos, tp = olc(q, kural)
            if len(q) == 2:
                top[kural][0] += n; top[kural][1] += pos; top[kural][2] += tp
            hucre.append(f"{n:5d}  {tp / max(n, 1):.2f}  {tp / max(pos, 1):.2f}")
        print(f"{' + '.join(q):24s} {pos:7d} | " + " | ".join(f"{h:^22s}" for h in hucre))
    print("\nİkili sorgular toplamı (mikro):")
    for kural, (n, pos, tp) in top.items():
        p, rr = tp / max(n, 1), tp / max(pos, 1)
        print(f"  {kural}: sonuç {n:4d}  kesinlik {p:.3f}  duyarlılık {rr:.3f}  F1 {2 * p * rr / max(p + rr, 1e-9):.3f}")


if __name__ == "__main__":
    main()
