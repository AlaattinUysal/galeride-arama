"""Uygulamaya gömülecek Türkçe kavram sözlüğünü (sozluk.db) üretir.

Tablolar Room'un dışa aktardığı şemadan (android/app/schemas/...DictionaryDatabase/<sürüm>.json)
birebir kurulur; böylece Room `createFromAsset` doğrulaması her zaman tutar.

Kalibrasyon ve eşikler ml/scripts/esik_secimi.py'den gelir (ml/sonuclar/esikler_v1.csv): her kavramın
merkez/ölçek değerleri (z = (skor - merkez) / ölçek), kendi z eşiği (minZ), asgari ham skoru (minScore).
Rakip grupları ml/sozluk/kavramlar_v1.csv'deki "grup" sütunundandır.

Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/sozluk_db_olustur.py
"""
import argparse
import datetime as dt
import json
import shutil
import sqlite3
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np
import pandas as pd

from ortak import KOK

PROJE = KOK.parent
SEMA_DIZINI = PROJE / "android" / "app" / "schemas" / "tr.ktu.fotobul.data.dictionary.DictionaryDatabase"
ASSETS = PROJE / "android" / "app" / "src" / "main" / "assets"


def tablolari_kur(con: sqlite3.Connection, sema: dict):
    db = sema["database"]
    for ent in db["entities"]:
        con.execute(ent["createSql"].replace("${TABLE_NAME}", ent["tableName"]))
        for ind in ent.get("indices", []):
            con.execute(ind["createSql"].replace("${TABLE_NAME}", ent["tableName"]))
    for q in db.get("setupQueries", []):
        con.execute(q)
    con.execute(f"PRAGMA user_version = {db['version']}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--surum", type=int, default=7, help="DictionaryDatabase.VERSION ile aynı olmalı")
    ap.add_argument("--kavramlar", default=str(KOK / "models" / "kavram_vektorleri_v1_ogrenilmis.npz"))
    ap.add_argument("--esikler", default=str(KOK / "sonuclar" / "esikler_v1.csv"))
    ap.add_argument("--ozet", default=str(KOK / "sonuclar" / "esik_secimi_ozet.txt"))
    ap.add_argument("--es_anlamlilar", default=str(KOK / "sozluk" / "es_anlamlilar_v1.csv"))
    ap.add_argument("--ust_kavramlar", default=str(KOK / "sozluk" / "ust_kavramlar_v1.csv"))
    ap.add_argument("--cikti", default=str(KOK / "models" / "sozluk.db"))
    a = ap.parse_args()

    sema = json.loads((SEMA_DIZINI / f"{a.surum}.json").read_text(encoding="utf-8"))

    k = np.load(a.kavramlar)
    ids, kokler, kategoriler, K = k["ids"], list(k["kokler"]), list(k["kategoriler"]), k["vektorler"]
    gruplar = list(k["gruplar"])
    kok_id = {kk: int(i) for kk, i in zip(kokler, ids)}

    e = pd.read_csv(a.esikler).set_index("kok")
    if list(e.index) != kokler:
        raise SystemExit("esikler_v1.csv kavram listesiyle uyuşmuyor; önce esik_secimi.py çalıştırılmalı.")
    ozet = Path(a.ozet).read_text(encoding="utf-8").splitlines()
    kalibrasyon_bilgisi = next((s for s in ozet if s.startswith("Seçilen kalibrasyon")), "")
    print(kalibrasyon_bilgisi)

    es = pd.read_csv(a.es_anlamlilar)
    ust = pd.read_csv(a.ust_kavramlar)
    eksik = sorted((set(es["kok"]) | set(ust["kok"])) - set(kokler))
    if eksik:
        raise SystemExit(f"Sözlükte olmayan kökler: {eksik}")

    cikti = Path(a.cikti)
    cikti.unlink(missing_ok=True)
    con = sqlite3.connect(cikti)
    tablolari_kur(con, sema)
    con.executemany(
        "INSERT INTO concept (id, root, category, vector, mean, std, rivalGroup, minZ, minScore) "
        "VALUES (?,?,?,?,?,?,?,?,?)",
        [
            (int(i), kk, kat, K[n].astype("<f4").tobytes(), float(e.at[kk, "merkez"]), float(e.at[kk, "olcek"]),
             gruplar[n], float(e.at[kk, "minZ"]), float(e.at[kk, "minScore"]))
            for n, (i, kk, kat) in enumerate(zip(ids, kokler, kategoriler))
        ],
    )
    con.executemany("INSERT INTO synonym (word, conceptId) VALUES (?,?)",
                    [(w, kok_id[kk]) for w, kk in zip(es["kelime"], es["kok"])])
    con.executemany("INSERT INTO hypernym (parent, conceptId) VALUES (?,?)",
                    [(p, kok_id[kk]) for p, kk in zip(ust["ust"], ust["kok"])])
    meta = {
        "surum": str(a.surum),
        "model": "MobileCLIP2-S0/dfndr2b",
        "vektor_boyutu": str(K.shape[1]),
        "kavram_sayisi": str(len(kokler)),
        "kalibrasyon_kumesi": "Flickr8k + COCO val + Places365 val (ref bolumleri)",
        "kalibrasyon": kalibrasyon_bilgisi,
        "olculen_kavram": str(int((e["kaynak"] != "varsayılan").sum())),
        "rakip_farki": kalibrasyon_bilgisi.split("rakip farkı G=")[1].split(",")[0],
        "olusturulma": dt.datetime.now().isoformat(timespec="seconds"),
    }
    # Renk + nesne bağlama kuralı (ml/scripts/renk_baglama.py dev bölümünde seçer)
    kural_dosyasi = KOK / "models" / "renk_kurali.json"
    if kural_dosyasi.exists():
        kural = json.loads(kural_dosyasi.read_text(encoding="utf-8"))
        meta["renk_olcut"] = kural["olcut"]
        meta["renk_farki"] = str(kural["fark"])
        print(f"Renk bağlama kuralı: {kural}")
    con.executemany("INSERT INTO meta (key, value) VALUES (?,?)", list(meta.items()))
    con.commit()
    con.execute("VACUUM")
    con.close()

    ASSETS.mkdir(parents=True, exist_ok=True)
    shutil.copy2(cikti, ASSETS / "sozluk.db")
    shutil.copy2(KOK / "models" / "clip_gorsel.onnx", ASSETS / "clip_gorsel.onnx")
    print(f"{len(kokler)} kavram, {len(es)} eş anlamlı, {len(ust)} üst kavram -> {cikti} "
          f"({cikti.stat().st_size / 1e3:.0f} KB); assets klasörüne kopyalandı.")


if __name__ == "__main__":
    main()
