"""Kullanıcı testi için emülatör fotoğraf kümesi (300 fotoğraf).

İlk 200 fotoğraf (data/emulator_200) korunur; Flickr8k'nin test bölümünden 100 fotoğraf eklenir:
50'si açıklamasında zor sahne/nesne kelimesi geçenlerden (park, çim, sahil, kar, sokak, dağ, bisiklet...),
50'si rastgele. Bu küme eşik seçiminde ve kavram öğrenmede kullanılmaz (esik_secimi.py dışarıda bırakır).

Çıktı: data/emulator_300/
Emülatöre yükleme:
  MSYS_NO_PATHCONV=1 adb push ml/data/emulator_300/. /sdcard/Pictures/Flickr8k/
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/emulator_kumesi.py
"""
import re
import shutil
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np

from esik_secimi import bolum
from etiket_kaynaklari import flickr_aciklamalar
from ortak import KOK

ZOR = r"\b(park|grass|grassy|lawn|beach|sand|snow|snowy|street|sidewalk|city|mountain|bike|bicycle|playground|swing|lake|river|ocean)\b"


def main():
    d = KOK / "data"
    eski = sorted(p.name for p in (d / "emulator_200").iterdir())
    cap = flickr_aciklamalar(d / "flickr8k" / "Flickr8k.token.txt")
    aday = sorted(a for a in cap if bolum(a) == "test" and a not in set(eski) and (d / "flickr8k" / "Flicker8k_Dataset" / a).exists())
    zor = [a for a in aday if re.search(ZOR, " ".join(cap[a]).lower())]
    rng = np.random.default_rng(26)
    secilen = list(rng.choice(zor, 50, replace=False))
    kalan = [a for a in aday if a not in set(secilen)]
    secilen += list(rng.choice(kalan, 50, replace=False))
    hedef = d / "emulator_300"
    hedef.mkdir(exist_ok=True)
    for a in eski:
        shutil.copy2(d / "emulator_200" / a, hedef / a)
    for a in secilen:
        shutil.copy2(d / "flickr8k" / "Flicker8k_Dataset" / a, hedef / a)
    print(f"{len(eski)} + {len(secilen)} = {len(list(hedef.iterdir()))} fotoğraf -> {hedef}")


if __name__ == "__main__":
    main()
