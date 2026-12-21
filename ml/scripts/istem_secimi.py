"""Zayıf kavramlar için İngilizce istem seçimi (Rapor 1.1.3).

Kavramın görsel modele hangi cümleyle anlatıldığı eşleşme kalitesini çok etkiler (ör. "a park" yerine
"people in a green park"). sozluk/istem_adaylari.csv'deki adaylar ile kavramın mevcut istemi, eşik
seçimindeki dev bölümünde yaygınlık ağırlıklı ortalama kesinlikle (AP) karşılaştırılır. Mevcut istemden
en az ESIK_IYILESME kadar iyi olan aday kavramlar_v1.csv'ye yazılır. Test bölümü kullanılmaz; asıl sonuç
esik_secimi.py'nin test ölçümüdür.

Çıktı: sozluk/kavramlar_v1.csv (istem sütunu güncellenir), sonuclar/istem_secimi.csv
Sonra: kavram_vektorleri.py -> esik_secimi.py -> sozluk_db_olustur.py
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/istem_secimi.py
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np
import open_clip
import pandas as pd

import esik_secimi as es
from kavram_vektorleri import AGIRLIK, MODEL_ADI, kavram_vektorleri
from ortak import KOK

ESIK_IYILESME = 0.02


def ortalama_kesinlik(s, y, w):
    o = np.argsort(-s)
    y = y[o]
    tp = np.cumsum(y)
    fp = np.cumsum(~y) * w
    return float(((tp / np.maximum(tp + fp, 1e-9)) * y).sum() / max(y.sum(), 1))


def main():
    sozluk = KOK / "sozluk" / "kavramlar_v1.csv"
    df = pd.read_csv(sozluk, keep_default_na=False)
    aday = pd.read_csv(KOK / "sozluk" / "istem_adaylari.csv", keep_default_na=False)
    kokler = df["kok"].tolist()
    kaynaklar, _ = es.yukle(kokler)
    Vd, Yd, Md = es.birlestir(kaynaklar, "dev")
    wd = es.agirlik(Yd, Md)
    model, _, _ = open_clip.create_model_and_transforms(MODEL_ADI, pretrained=AGIRLIK)
    model.eval()
    tok = open_clip.get_tokenizer(MODEL_ADI)

    satirlar = []
    for kok, g in aday.groupby("kok", sort=False):
        j = kokler.index(kok)
        m = Md[:, j]
        y = Yd[m, j]
        if y.sum() < es.MIN_POZITIF:
            print(f"  {kok}: dev'de {int(y.sum())} olumlu, atlandı")
            continue
        eski = df.at[j, "clip_istemi_en"]
        istemler = [eski] + [i for i in g["istem"] if i != eski]
        V = kavram_vektorleri(model, tok, istemler)
        ap = [ortalama_kesinlik(Vd[m] @ v, y, wd[j]) for v in V]
        b = int(np.argmax(ap))
        yeni = istemler[b] if ap[b] >= ap[0] + ESIK_IYILESME else eski
        if yeni != eski:
            df.at[j, "clip_istemi_en"] = yeni
        satirlar.append(dict(kok=kok, eski=eski, ap_eski=round(ap[0], 3), yeni=yeni,
                             ap_yeni=round(max(ap[0], ap[b]) if yeni != eski else ap[0], 3), dev_pozitif=int(y.sum())))
        print(f"  {kok:14s} AP {ap[0]:.3f} -> {satirlar[-1]['ap_yeni']:.3f}  {eski!r} -> {yeni!r}")
    df.to_csv(sozluk, index=False)
    pd.DataFrame(satirlar).to_csv(KOK / "sonuclar" / "istem_secimi.csv", index=False)
    d = [s for s in satirlar if s["yeni"] != s["eski"]]
    print(f"{len(d)}/{len(satirlar)} kavramın istemi değişti -> {sozluk}")


if __name__ == "__main__":
    main()
