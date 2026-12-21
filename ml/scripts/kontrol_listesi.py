"""Kullanıcı testlerinde bildirilen hataların kontrol listesi (emülatördeki 300 fotoğraf).

Telefondaki arama mantığını birebir taklit eder: kavrama özel eşik (z, ham skor), sorgu-duyarlı rakip
grubu kuralı, tam/kısmi eşleşme. Her sözlük değişikliğinden sonra çalıştırılır.
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/kontrol_listesi.py [--vektorler ...] [--esikler ...] [--ozet ...]
"""
import argparse
import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np
import pandas as pd

from etiket_kaynaklari import flickr_aciklamalar
from ortak import KOK


# (sorgu adı, kavram kümeleri listesi: her küme bir terim, terim içinde VEYA)
SORGULAR = [
    ("banyo", [["banyo"]]), ("kum", [["kum"]]), ("park", [["park"]]), ("kar", [["kar"]]),
    ("bisiklet", [["bisiklet"]]), ("köpek", [["köpek", "kangal", "pitbull", "golden retriever"]]),
    ("kedi", [["kedi", "van kedisi"]]), ("sahilde gün batımı", [["sahil"], ["gün batımı"]]),
    ("sahil deniz", [["sahil"], ["deniz"]]), ("karda köpek", [["kar"], ["köpek", "kangal", "pitbull", "golden retriever"]]),
    ("çocuklar", [["çocuk"]]), ("oyun parkı", [["oyun parkı"]]), ("çim", [["çim"]]),
]
FOTOGRAFLAR = {
    "2844641033_dab3715a99.jpg": "kumda oynayan çocuk (kar/banyo olmamalı)",
    "2436081047_bca044c1d3.jpg": "salıncaktan atlayan kız (bisiklet olmamalı)",
    "2900274587_f2cbca4c58.jpg": "su üstünde gün batımı",
    "138718600_f430ebca17.jpg": "çimde oturan iki kız, bisikletler (park olmamalı)",
    "2762301555_48a0d0aa24.jpg": "havluya sarılı bebek, havuz (gülen/güneş gözlüğü olmamalı)",
}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--vektorler", default=str(KOK / "models" / "kavram_vektorleri_v1_ogrenilmis.npz"))
    ap.add_argument("--esikler", default=str(KOK / "sonuclar" / "esikler_v1.csv"))
    ap.add_argument("--ozet", default=str(KOK / "sonuclar" / "esik_secimi_ozet.txt"))
    a = ap.parse_args()
    kv = np.load(a.vektorler)
    kokler, gruplar, K = list(kv["kokler"]), kv["gruplar"], kv["vektorler"]
    e = pd.read_csv(a.esikler, keep_default_na=False)
    ozet = Path(a.ozet).read_text(encoding="utf-8")
    g = float(ozet.split("rakip farkı G=")[1].split(",")[0])
    mu, sd = e["merkez"].to_numpy(), e["olcek"].to_numpy()
    tz, ts = e["minZ"].to_numpy(), e["minScore"].to_numpy()
    kj = {k: j for j, k in enumerate(kokler)}

    f = np.load(KOK / "models" / "flickr8k_vektorleri.npz")
    emu = set(os.listdir(KOK / "data" / "emulator_300"))
    sec = np.array([a in emu for a in f["adlar"]])
    adlar, S = f["adlar"][sec], f["vektorler"][sec] @ K.T
    Z = (S - mu) / sd
    cap = flickr_aciklamalar(KOK / "data" / "flickr8k" / "Flickr8k.token.txt")

    def gecer(i, j, sorgu):
        if not (Z[i, j] >= tz[j] and S[i, j] >= ts[j]):
            return False
        if not gruplar[j]:
            return True
        rk = [r for r in np.where(gruplar == gruplar[j])[0] if r != j and r not in sorgu]
        return not rk or S[i, rk].max() - S[i, j] <= g + 1e-9

    print(f"Emülatör kümesi: {len(adlar)} fotoğraf | G={g}\n")
    for ad, terimler in SORGULAR:
        sorgu = {kj[k] for t in terimler for k in t}
        eslesen = np.array([sum(any(gecer(i, kj[k], sorgu) for k in t) for t in terimler) for i in range(len(adlar))])
        tam = np.where(eslesen == len(terimler))[0]
        kismi = np.where((eslesen > 0) & (eslesen < len(terimler)))[0]
        ornek = "; ".join(cap[adlar[i]][0][:45] for i in tam[:3])
        print(f"{ad:20s} tam {len(tam):3d}  kısmi {len(kismi):3d} | {ornek}")
    print()
    for a, aciklama in FOTOGRAFLAR.items():
        i = int(np.where(adlar == a)[0][0])
        etiket = [kokler[j] for j in range(len(kokler)) if gecer(i, j, set())]
        print(f"{aciklama:40s} -> {', '.join(etiket) or '(etiket yok)'}")


if __name__ == "__main__":
    main()
