"""Önceki sürümün kavram eşiklerini sabitler: yeni kavram eklenince eski sorgular değişmesin.

Neden: esik_secimi.py bazı ortak değerleri (ölçülemeyen kavramların varsayılan eşiği, genel asgari
skor) tüm kavramlar üzerinden seçer. Sözlüğe yeni kavram eklenince bu değerler kayabilir ve vektörü
hiç değişmeyen eski kavramların eşikleri de değişir. Kullanıcı açısından eski sorguların doğru/yanlış
oranı değişmemelidir; bu yüzden sabit dosyada bulunan kavramların satırları (merkez, ölçek, minZ,
minScore ve ölçüm sütunları) olduğu gibi geri yazılır. Yalnızca yeni kavramlar yeni eşiklerle gelir.

Kullanım (esik_secimi.py'den sonra, sozluk_db_olustur.py'den önce):
  ml/.venv/Scripts/python -I ml/scripts/esik_sabitle.py [--sabit sonuclar/esikler_v1_sabit_surum6.csv]
"""
import argparse
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import pandas as pd

from ortak import KOK


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--esikler", default=str(KOK / "sonuclar" / "esikler_v1.csv"))
    ap.add_argument("--sabit", default=str(KOK / "sonuclar" / "esikler_v1_sabit_surum6.csv"))
    a = ap.parse_args()

    e = pd.read_csv(a.esikler, keep_default_na=False)
    s = pd.read_csv(a.sabit, keep_default_na=False).set_index("kok")
    if set(s.columns) - set(e.columns):
        raise SystemExit("Sütunlar uyuşmuyor.")
    ortak = e["kok"].isin(s.index)
    degisen = 0
    for i in e.index[ortak]:
        k = e.at[i, "kok"]
        if int(e.at[i, "id"]) != int(s.at[k, "id"]):
            raise SystemExit(f"{k}: id uyuşmuyor")
        eski = e.loc[i, ["merkez", "olcek", "minZ", "minScore"]].astype(float).round(6).tolist()
        for c in s.columns:
            e.at[i, c] = s.at[k, c]
        degisen += eski != e.loc[i, ["merkez", "olcek", "minZ", "minScore"]].astype(float).round(6).tolist()
    e.to_csv(a.esikler, index=False)
    print(f"Sabitlenen kavram: {int(ortak.sum())} (eşiği geri alınan: {degisen}); "
          f"yeni eşikli kavram: {int((~ortak).sum())} -> {a.esikler}")


if __name__ == "__main__":
    main()
