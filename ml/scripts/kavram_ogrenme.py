"""Kavram vektörlerini etiketli fotoğraflarla iyileştirme (bilgisayarda, bir kez; Rapor 1.1.1, 1.1.3, 2.1).

Sıfır örnekli yaklaşımda kavram yalnızca bir İngilizce cümlenin metin vektörüyle temsil edilir; "park", "çim" gibi
kavramlarda olumlu ve olumsuz fotoğrafların skorları iç içe geçer ve hiçbir eşik ikisini ayıramaz. Burada her
kavram için metin vektöründen başlayan bir doğrusal sınıflandırıcı (lojistik regresyon) etiketli fotoğraflarla
eğitilir; ağırlıkların metin vektöründen uzaklaşması cezalandırılır (veri kümesine özgü alışkanlıkları,
ör. "çim = köpek", öğrenmesin diye). Sonuç yine kavram başına tek bir 512 boyutlu vektördür: telefon aynı
iç çarpımı yapar, arama sırasında hiçbir model çalışmaz.

Veri: esik_secimi.py'deki etiketler ve bölümler. Eğitim yalnızca "ref" bölümünde yapılır; ceza katsayısı
(LAMBDA) "dev" bölümündeki ortalama AP'ye göre seçilir; eşikler yine dev'de, ölçüm test'te yapılır.
Ref'te yeterli olumlu örneği olmayan kavramlar metin vektörünü korur. Emülatör fotoğrafları kullanılmaz.

Çıktı: ml/models/kavram_vektorleri_v1_ogrenilmis.npz (kavram_vektorleri_v1.npz ile aynı alanlar + ogrenilmis)
       ml/sonuclar/kavram_ogrenme.csv (kavram başına dev AP: metin / öğrenilmiş)
Sonra: esik_secimi.py --vektorler models/kavram_vektorleri_v1_ogrenilmis.npz
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/kavram_ogrenme.py
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np
import pandas as pd
import torch

import esik_secimi as es
from ortak import KOK

LAMBDA_IZGARA = [0.003, 0.01, 0.03, 0.1, 0.3]
OLCEK = 50.0  # lojistik regresyonda kosinüs skorunun ölçeği (CLIP'in sıcaklık katsayısı mertebesi)
ADIM = 400
MIN_POZITIF_REF = 20


def egit(V, Y, M, T, lam, secili):
    """Tüm seçili kavramlar birlikte, maskeli ve sınıf dengeli ikili çapraz entropiyle eğitilir."""
    torch.manual_seed(0)
    X = torch.tensor(V)
    y = torch.tensor(Y[:, secili], dtype=torch.float32)
    m = torch.tensor(M[:, secili], dtype=torch.float32)
    t = torch.tensor(T[secili])
    pos = (y * m).sum(0)
    neg = ((1 - y) * m).sum(0)
    pw = (neg / pos.clamp(min=1)).clamp(max=200)
    W = (t * OLCEK).clone().requires_grad_(True)
    b = (-(X @ t.T * OLCEK).mean(0)).detach().clone().requires_grad_(True)
    opt = torch.optim.Adam([W, b], lr=0.05)
    for _ in range(ADIM):
        opt.zero_grad()
        z = X @ W.T + b
        kayip = torch.nn.functional.binary_cross_entropy_with_logits(z, y, pos_weight=pw, reduction="none")
        kayip = (kayip * m).sum(0) / m.sum(0).clamp(min=1)
        ceza = ((W / OLCEK - t) ** 2).sum(1)
        (kayip + lam * OLCEK * ceza).mean().backward()
        opt.step()
    W = W.detach().numpy()
    return W / np.linalg.norm(W, axis=1, keepdims=True)


def ortalama_kesinlik(s, y, w):
    o = np.argsort(-s)
    y = y[o]
    tp = np.cumsum(y)
    fp = np.cumsum(~y) * w
    return float(((tp / np.maximum(tp + fp, 1e-9)) * y).sum() / max(y.sum(), 1))


def ap_hepsi(V, Y, M, K, w, kavramlar):
    S = V @ K.T
    return np.array([ortalama_kesinlik(S[M[:, j], j], Y[M[:, j], j], w[j]) for j in kavramlar])


def main():
    kv = np.load(KOK / "models" / "kavram_vektorleri_v1.npz")
    kokler, T = list(kv["kokler"]), kv["vektorler"]
    kaynaklar, _ = es.yukle(kokler)
    Vr, Yr, Mr = es.birlestir(kaynaklar, "ref")
    Vd, Yd, Md = es.birlestir(kaynaklar, "dev")
    wd = es.agirlik(Yd, Md)
    secili = np.where(((Yr & Mr).sum(0) >= MIN_POZITIF_REF) & ((Yd & Md).sum(0) >= 5))[0]
    print(f"Eğitim (ref): {len(Vr)} fotoğraf | öğrenilecek kavram: {len(secili)} / {len(kokler)}")

    ap_metin = ap_hepsi(Vd, Yd, Md, T, wd, secili)
    en = None
    for lam in LAMBDA_IZGARA:
        Ws = egit(Vr, Yr, Mr, T, lam, secili)
        K = T.copy()
        K[secili] = Ws
        ap = ap_hepsi(Vd, Yd, Md, K, wd, secili)
        print(f"  LAMBDA={lam:<6} dev ortalama AP {ap.mean():.3f} (metin {ap_metin.mean():.3f})")
        if en is None or ap.mean() > en[0]:
            en = (ap.mean(), lam, K, ap)
    _, lam, K, ap = en
    # Dev'de metin vektöründen kötü çıkan kavram metin vektörünü korur.
    geri = ap < ap_metin
    K[secili[geri]] = T[secili[geri]]
    ogrenilmis = np.zeros(len(kokler), bool)
    ogrenilmis[secili[~geri]] = True
    print(f"Seçilen LAMBDA={lam}; öğrenilmiş: {ogrenilmis.sum()} kavram, metne dönen: {geri.sum()}")

    np.savez(KOK / "models" / "kavram_vektorleri_v1_ogrenilmis.npz",
             ids=kv["ids"], kokler=kv["kokler"], kategoriler=kv["kategoriler"], gruplar=kv["gruplar"],
             vektorler=K.astype(np.float32), ogrenilmis=ogrenilmis)
    pd.DataFrame(dict(kok=[kokler[j] for j in secili], dev_ap_metin=np.round(ap_metin, 3),
                      dev_ap_ogrenilmis=np.round(ap, 3),
                      ogrenilmis=~geri, kosinus_metinle=np.round((K[secili] * T[secili]).sum(1), 3))
                 ).to_csv(KOK / "sonuclar" / "kavram_ogrenme.csv", index=False)
    print(f"-> models/kavram_vektorleri_v1_ogrenilmis.npz, sonuclar/kavram_ogrenme.csv")


if __name__ == "__main__":
    main()
