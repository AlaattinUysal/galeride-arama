"""Kavram bazında kalibrasyon istatistiklerini karşılaştırır (Rapor 1.1.3).

Sorun: referans kümede çok yaygın kavramlarda (Flickr8k'de fotoğrafların ~%25'i köpek) ortalama ve std
pozitiflerden şişer; z eşiği yalnızca en belirgin örnekleri geçirir (tek başına "köpek" duyarlılığı 0.15).

Kalibrasyon türleri (z = (skor - merkez) / ölçek):
  ortalama : merkez = ortalama, ölçek = std                        (şimdiki)
  medyan   : merkez = medyan,   ölçek = 1.4826 * MAD               (aykırı değere dayanıklı)
  kirpik   : en yüksek %25 skor atılır, kalanın ortalama / std'si  (pozitifleri dışarıda bırakmaya çalışır)

Her tür için yöntem C (z >= T ve kategori farkı <= G) eşikleri dev'de seçilir, test'te raporlanır.
Ayrıca ikili sorgular sorgu-duyarlı kategori kuralıyla (S3) ölçülür.
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/kalibrasyon_karsilastirma.py
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np

from bilesik_sorgu_analizi import CIFTLER
from esik_analizi import ANAHTAR, f1_makro, zayif_etiketler
from ortak import KOK


def istatistik(Sref, tur):
    if tur == "ortalama":
        return Sref.mean(0), Sref.std(0)
    if tur == "medyan":
        med = np.median(Sref, 0)
        return med, 1.4826 * np.median(np.abs(Sref - med), 0)
    esik = np.quantile(Sref, 0.75, axis=0)
    kirp = np.where(Sref <= esik, Sref, np.nan)
    return np.nanmean(kirp, 0), np.nanstd(kirp, 0)


def main():
    k = np.load(KOK / "models" / "kavram_vektorleri_v0.npz")
    kokler, kat, K = list(k["kokler"]), np.array(k["kategoriler"]), k["vektorler"]
    r = np.load(KOK / "models" / "flickr8k_vektorleri.npz")
    adlar, V = r["adlar"], r["vektorler"]
    d = KOK / "data" / "flickr8k"
    bol = {b: {s.strip() for s in (d / f"Flickr_8k.{b}Images.txt").read_text().splitlines() if s.strip()}
           for b in ("train", "dev", "test")}
    S = V @ K.T
    Y = zayif_etiketler(adlar, kokler, d / "Flickr8k.token.txt")
    egitim, dev, test = (np.array([a in bol[b] for a in adlar]) for b in ("train", "dev", "test"))
    sut = [j for j, kk in enumerate(kokler) if kk in ANAHTAR and Y[dev, j].sum() >= 5 and Y[test, j].sum() >= 5]

    def fark(js_sorgu, j):
        rakip = kat == kat[j]
        rakip &= ~np.isin(np.arange(len(kokler)), js_sorgu)
        rakip[j] = True
        return S[:, rakip].max(1) - S[:, j]

    tekli_fark = np.stack([fark([j], j) for j in range(len(kokler))], 1)
    kopek = kokler.index("köpek")

    print(f"{'kalibrasyon':10s} {'T':>5s} {'G':>5s} | test: kesinlik duyarlılık F1 | köpek duy. | ikili (S3) kes. duy. F1")
    for tur in ["ortalama", "medyan", "kirpik"]:
        mu, sd = istatistik(S[egitim], tur)
        Z = (S - mu) / sd
        en_iyi = None
        for T in np.arange(1.0, 6.01, 0.25):
            for G in [0.0, 0.01, 0.02, 0.03, 0.05]:
                f = f1_makro((Z[dev] >= T) & (tekli_fark[dev] <= G + 1e-9), Y[dev], sut)[2]
                if en_iyi is None or f > en_iyi[0]:
                    en_iyi = (f, T, G)
        _, T, G = en_iyi
        P = (Z >= T) & (tekli_fark <= G + 1e-9)
        p, rr, f = f1_makro(P[test], Y[test], sut)
        kd = (P[test, kopek] & Y[test, kopek]).sum() / Y[test, kopek].sum()

        dt = dev | test
        n = pos = tp = 0
        for a, b in CIFTLER:
            js = [kokler.index(a), kokler.index(b)]
            Pq = np.all([(Z[dt, j] >= T) & (fark(js, j)[dt] <= G + 1e-9) for j in js], 0)
            yq = Y[dt][:, js].all(1)
            n += Pq.sum(); pos += yq.sum(); tp += (Pq & yq).sum()
        pp, pr = tp / max(n, 1), tp / max(pos, 1)
        print(f"{tur:10s} {T:5.2f} {G:5.2f} | {p:13.3f} {rr:10.3f} {f:6.3f} | {kd:10.3f} | "
              f"{pp:15.3f} {pr:5.3f} {2 * pp * pr / max(pp + pr, 1e-9):5.3f}")
        np.savez(KOK / "models" / f"kalibrasyon_{tur}.npz", merkez=mu.astype(np.float32), olcek=sd.astype(np.float32), T=T, G=G)


if __name__ == "__main__":
    main()
