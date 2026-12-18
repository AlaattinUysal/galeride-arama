"""Sözlük v1 için kalibrasyon ve kavrama özel eşik seçimi; v0 ile karşılaştırma (Rapor 1.1.3).

Veri: Flickr8k (8.091), COCO 2017 val (5.000), Places365 val (36.500) görsel vektörleri.
Etiketler: bkz. etiket_kaynaklari.py (güçlü: COCO nesneleri, Places sahneleri; zayıf: açıklamalar).
Her kaynak dosya adına göre kalıcı olarak üçe bölünür: %40 kalibrasyon (ref), %30 eşik seçimi (dev), %30 test.
Eşikler yalnızca dev'de seçilir, tüm sonuçlar test'te raporlanır.

Etiketleme kuralı (telefondakiyle aynı, tek kavramlı sorgu):
  z = (skor - merkez) / ölçek >= T_kavram   ve   skor >= S_min   ve   (rakip grubundaki en iyi skor - skor) <= G

Yaygınlık düzeltmesi: Places365'te her sahne türü fotoğrafların ~%0,3'üdür; bu oranla seçilen eşik gerçek
galeriye göre aşırı katı olur. Bu yüzden kavramın ölçülen kümedeki yaygınlığı HEDEF_YAYGINLIK'tan düşükse
yanlış pozitifler, kavram galeride en az o sıklıkta bulunuyormuş gibi ağırlıklandırılır.
Ölçülemeyen kavramlar temkinli varsayılan eşik alır (ölçülen kavramların eşiklerinin üst %10'u).

Çıktılar:
  ml/sonuclar/esikler_v1.csv        kavram başına merkez, ölçek, minZ, minScore, kaynak, test ölçümü
  ml/sonuclar/esik_secimi_ozet.txt  karşılaştırma tablosu
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/esik_secimi.py
"""
import hashlib
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np
import pandas as pd

import etiket_kaynaklari as ek
from kalibrasyon_karsilastirma import istatistik
from ortak import KOK

T_IZGARA = np.round(np.arange(1.0, 9.01, 0.25), 2)
S_IZGARA = np.round(np.concatenate([[0.0], np.arange(0.10, 0.221, 0.01)]), 3)
G_IZGARA = [0.0, 0.005, 0.01, 0.02, 0.03, 0.05]
MIN_POZITIF = 20  # dev'de bu kadar olumlu örneği olan kavrama kendi eşiği verilir
HEDEF_YAYGINLIK = 0.05
PLACES_REF = 6000  # Places kalibrasyon payı (Flickr/COCO'yu ezmesin diye seyreltilir)


def bolum(ad):
    h = int(hashlib.md5(ad.encode()).hexdigest(), 16) % 10
    return "ref" if h < 4 else ("dev" if h < 7 else "test")


def yukle(kokler):
    d = KOK / "data"
    kaynaklar = []
    f = np.load(KOK / "models" / "flickr8k_vektorleri.npz")
    Yz, Mz = ek.zayif(f["adlar"], ek.flickr_aciklamalar(d / "flickr8k" / "Flickr8k.token.txt"), kokler)
    kaynaklar.append(dict(ad="flickr", adlar=f["adlar"], V=f["vektorler"], Y=Yz, M=Mz, guclu=np.zeros_like(Mz)))
    c = np.load(KOK / "models" / "coco_val_vektorleri.npz")
    Yg, Mg, cap = ek.coco_etiketleri(c["adlar"], d / "coco" / "annotations", kokler)
    Yz, Mz = ek.zayif(c["adlar"], cap, kokler)
    kaynaklar.append(dict(ad="coco", adlar=c["adlar"], V=c["vektorler"], Y=np.where(Mg, Yg, Yz),
                          M=Mg | Mz, guclu=Mg.copy()))
    p = np.load(KOK / "models" / "places_val_vektorleri.npz")
    Yg, Mg = ek.places_etiketleri(p["adlar"], d / "places365", kokler)
    kaynaklar.append(dict(ad="places", adlar=p["adlar"], V=p["vektorler"], Y=Yg, M=Mg, guclu=Mg.copy()))
    # COCO'da güçlü etiketi olan nesne kavramı zayıf kaynaklarda ölçülmez. Places'taki mekân kavramları ise
    # açıklamalardan (insan içeren Flickr/COCO fotoğrafları) da ölçülür: Places fotoğrafları manzara ağırlıklıdır,
    # galerideki "sahilde insanlar" türü fotoğrafları temsil etmez.
    guclu_kavram = np.any([k["guclu"].any(0) for k in kaynaklar], axis=0)
    coco_nesne = kaynaklar[1]["guclu"].any(0)
    for k in kaynaklar:
        k["M"] = k["M"] & (k["guclu"] | ~coco_nesne[None, :])
        k["bolum"] = np.array([bolum(a) for a in k["adlar"]])
    return kaynaklar, guclu_kavram


def birlestir(kaynaklar, b):
    sec = [k["bolum"] == b for k in kaynaklar]
    V = np.vstack([k["V"][s] for k, s in zip(kaynaklar, sec)])
    Y = np.vstack([k["Y"][s] for k, s in zip(kaynaklar, sec)])
    M = np.vstack([k["M"][s] for k, s in zip(kaynaklar, sec)])
    return V, Y, M


def rakip_farki(S, gruplar):
    gap = np.zeros_like(S)
    for g in set(gruplar) - {""}:
        j = np.where(gruplar == g)[0]
        gap[:, j] = S[:, j].max(1, keepdims=True) - S[:, j]
    return gap


def agirlik(Y, M):
    """Kavram başına yanlış pozitif ağırlığı: yaygınlık hedefin altındaysa olumsuzlar seyreltilir."""
    pos, neg = (Y & M).sum(0), (~Y & M).sum(0)
    p = pos / np.maximum(pos + neg, 1)
    return np.where((p > 0) & (p < HEDEF_YAYGINLIK),
                    (pos / np.maximum(neg, 1)) * (1 - HEDEF_YAYGINLIK) / HEDEF_YAYGINLIK, 1.0)


def sayim(P, Y, M, w=None):
    tp = (P & Y & M).sum(0)
    fp = (P & ~Y & M).sum(0) * (1.0 if w is None else w)
    fn = (~P & Y & M).sum(0)
    return tp, fp, fn


def f1(tp, fp, fn):
    p = np.where(tp + fp > 0, tp / np.maximum(tp + fp, 1), 0.0)
    r = np.where(tp + fn > 0, tp / np.maximum(tp + fn, 1), 0.0)
    return p, r, np.where(p + r > 0, 2 * p * r / np.maximum(p + r, 1e-9), 0.0)


def makro(P, Y, M, sut, w=None):
    p, r, f = f1(*sayim(P[:, sut], Y[:, sut], M[:, sut], None if w is None else w[sut]))
    return p.mean(), r.mean(), f.mean()


def main():
    kv = np.load(KOK / "models" / "kavram_vektorleri_v1.npz")
    kokler, gruplar, kategoriler, K = list(kv["kokler"]), kv["gruplar"], kv["kategoriler"], kv["vektorler"]
    kaynaklar, guclu_kavram = yukle(kokler)

    # --- kalibrasyon: üç kaynağın ref bölümleri (Places seyreltilmiş) ---
    rng = np.random.default_rng(0)
    ref = []
    for k in kaynaklar:
        i = np.where(k["bolum"] == "ref")[0]
        if k["ad"] == "places" and len(i) > PLACES_REF:
            i = rng.choice(i, PLACES_REF, replace=False)
        ref.append(k["V"][i])
    Sref = np.vstack(ref) @ K.T

    Vd, Yd, Md = birlestir(kaynaklar, "dev")
    Vt, Yt, Mt = birlestir(kaynaklar, "test")
    Sd, St = Vd @ K.T, Vt @ K.T
    Gd, Gt = rakip_farki(Sd, gruplar), rakip_farki(St, gruplar)

    pos_dev = (Yd & Md).sum(0)
    wd, wt = agirlik(Yd, Md), agirlik(Yt, Mt)
    olculebilir = np.where((pos_dev >= 5) & ((Yt & Mt).sum(0) >= 5))[0]
    print(f"Kavram: {len(kokler)} | ölçülebilir: {len(olculebilir)} "
          f"(güçlü {int(guclu_kavram[olculebilir].sum())}, zayıf {int((~guclu_kavram[olculebilir]).sum())}) | "
          f"dev {len(Vd)} / test {len(Vt)} fotoğraf | ref {len(Sref)}")

    satirlar = []
    sonuc = {}
    for tur in ["ortalama", "kirpik", "medyan"]:
        mu, sd = istatistik(Sref, tur)
        Zd, Zt = (Sd - mu) / sd, (St - mu) / sd
        # 1) Ortak G (S=0), 2) ortak (T, S)
        en = None
        for G in G_IZGARA:
            for T in T_IZGARA:
                f = makro((Zd >= T) & (Gd <= G + 1e-9), Yd, Md, olculebilir, wd)[2]
                if en is None or f > en[0]:
                    en = (f, G, T)
        G = en[1]
        en = None
        for T in T_IZGARA:
            for S in S_IZGARA:
                f = makro((Zd >= T) & (Sd >= S) & (Gd <= G + 1e-9), Yd, Md, olculebilir, wd)[2]
                if en is None or f > en[0]:
                    en = (f, T, S)
        _, T0, S0 = en
        # 3) Kavrama özel (T, S) (G sabit); örneği az olan kavram ortak (T0, S0)'ı kullanır.
        Tk = np.full(len(kokler), T0)
        Sk = np.full(len(kokler), S0)
        for j in np.where(pos_dev >= MIN_POZITIF)[0]:
            y, m, gj = Yd[:, j], Md[:, j], Gd[:, j] <= G + 1e-9
            adaylar = []
            for T in T_IZGARA:
                for S in S_IZGARA:
                    Pj = (Zd[:, j] >= T) & (Sd[:, j] >= S) & gj
                    tp, fp, fn = (Pj & y & m).sum(), (Pj & ~y & m).sum() * wd[j], (~Pj & y & m).sum()
                    ff = 2 * tp / max(2 * tp + fp + fn, 1)
                    adaylar.append((ff, -abs(T - T0) - 10 * abs(S - S0), T, S))  # eşitlikte ortağa en yakın
            _, _, Tk[j], Sk[j] = max(adaylar)
        # Temkinli varsayılan: kendi eşiği seçilemeyen kavramlar, seçilenlerin üst %10'unu alır.
        ozel = pos_dev >= MIN_POZITIF
        Tk[~ozel] = np.quantile(Tk[ozel], 0.9)
        Sk[~ozel] = np.quantile(Sk[ozel], 0.9)
        Pt_ortak = (Zt >= T0) & (St >= S0) & (Gt <= G + 1e-9)
        Pt_ozel = (Zt >= Tk) & (St >= Sk) & (Gt <= G + 1e-9)
        sonuc[tur] = dict(mu=mu, sd=sd, G=G, T0=T0, S0=S0, Tk=Tk, Sk=Sk, Pt_ozel=Pt_ozel,
                          ortak=makro(Pt_ortak, Yt, Mt, olculebilir, wt), ozel=makro(Pt_ozel, Yt, Mt, olculebilir, wt))
        print(f"  {tur:8s} G={G} T0={T0} S0={S0} | test makro (kes/duy/F1) ortak eşik "
              + "/".join(f"{x:.3f}" for x in sonuc[tur]["ortak"]) + " | kavrama özel "
              + "/".join(f"{x:.3f}" for x in sonuc[tur]["ozel"]))

    secilen = max(sonuc, key=lambda t: makro(  # kalibrasyon türü de dev'de seçilir
        (((Sd - sonuc[t]["mu"]) / sonuc[t]["sd"]) >= sonuc[t]["Tk"]) & (Sd >= sonuc[t]["Sk"]) & (Gd <= sonuc[t]["G"] + 1e-9),
        Yd, Md, olculebilir, wd)[2])
    r = sonuc[secilen]
    print(f"Seçilen kalibrasyon (dev'e göre): {secilen}")

    # --- v0 ile karşılaştırma: ilk 100 kavram, eski kural (kategori içi fark, Flickr kalibrasyonu, T=4.5) ---
    v0 = np.arange(100)
    kat0 = np.array(kategoriler[:100])
    f = kaynaklar[0]
    egitim = {l.strip() for l in open(KOK / "data" / "flickr8k" / "Flickr_8k.trainImages.txt") if l.strip()}
    mu0, sd0 = istatistik(f["V"][np.array([a in egitim for a in f["adlar"]])] @ K[v0].T, "kirpik")
    S0t = St[:, v0]
    best = np.zeros_like(S0t)
    for c in set(kat0):
        j = kat0 == c
        best[:, j] = S0t[:, j].max(1, keepdims=True)
    P_v0 = np.zeros_like(Mt)
    P_v0[:, v0] = (((S0t - mu0) / sd0) >= 4.5) & (best - S0t <= 0.01 + 1e-9)
    ortak100 = [j for j in olculebilir if j < 100]
    guc = [j for j in olculebilir if guclu_kavram[j]]
    zay = [j for j in olculebilir if not guclu_kavram[j]]

    def satir(ad, P, sut):
        p, rr, ff = makro(P, Yt, Mt, sut, wt)
        return f"{ad:46s} {len(sut):4d} kavram | kesinlik {p:.3f}  duyarlılık {rr:.3f}  F1 {ff:.3f}"

    ozet = [f"Test kümesi: {len(Vt)} fotoğraf (Flickr8k + COCO val + Places365 val, eşik seçiminde kullanılmadı)",
            f"Seçilen kalibrasyon: {secilen}, rakip farkı G={r['G']}, ortak eşik T0={r['T0']}, asgari skor S0={r['S0']}",
            f"Ölçüt: yaygınlık düzeltmeli (hedef %{HEDEF_YAYGINLIK * 100:.0f}) kesinlik/duyarlılık/F1, kavramlar üzerinden makro ortalama",
            "", "Aynı 100 kavram (v0 sözlüğündekiler), aynı test fotoğrafları:",
            satir("  v0: Flickr kalibrasyonu, kategori kuralı, T=4.5", P_v0, ortak100),
            satir("  v1: karma kalibrasyon, rakip grubu, özel eşik", r["Pt_ozel"], ortak100),
            "", "v1, ölçülebilen tüm kavramlar:",
            satir("  güçlü etiketli (COCO nesneleri, Places sahneleri)", r["Pt_ozel"], guc),
            satir("  zayıf etiketli (açıklamalardan)", r["Pt_ozel"], zay)]
    print("\n".join(ozet))

    tp, fp, fn = sayim(r["Pt_ozel"], Yt, Mt, wt)
    p, rr, ff = f1(tp, fp, fn)
    tp0, fp0, fn0 = sayim(P_v0, Yt, Mt, wt)
    p0, r0, f0 = f1(tp0, fp0, fn0)
    for j, k in enumerate(kokler):
        olc = j in set(olculebilir)
        satirlar.append(dict(
            id=int(kv["ids"][j]), kok=k, grup=gruplar[j], merkez=float(r["mu"][j]), olcek=float(r["sd"][j]),
            minZ=float(r["Tk"][j]), minScore=float(r["Sk"][j]),
            kaynak=("güçlü" if guclu_kavram[j] else "zayıf") if olc else "varsayılan",
            ozel_esik=bool(pos_dev[j] >= MIN_POZITIF), dev_pozitif=int(pos_dev[j]),
            test_pozitif=int((Yt[:, j] & Mt[:, j]).sum()) if olc else 0,
            test_kesinlik=round(float(p[j]), 3) if olc else None, test_duyarlilik=round(float(rr[j]), 3) if olc else None,
            test_f1=round(float(ff[j]), 3) if olc else None,
            v0_test_f1=round(float(f0[j]), 3) if olc and j < 100 else None))
    cikti = KOK / "sonuclar"
    cikti.mkdir(exist_ok=True)
    pd.DataFrame(satirlar).to_csv(cikti / "esikler_v1.csv", index=False)
    (cikti / "esik_secimi_ozet.txt").write_text("\n".join(ozet) + "\n", encoding="utf-8")
    print(f"-> {cikti / 'esikler_v1.csv'}")


if __name__ == "__main__":
    main()
