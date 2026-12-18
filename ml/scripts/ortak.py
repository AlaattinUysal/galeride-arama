"""Betiklerin ortak yardımcıları. Telefondaki ön işlemenin Python karşılığı burada."""
from pathlib import Path

import numpy as np
from PIL import Image, ImageOps

KOK = Path(__file__).resolve().parents[1]
BOYUT = 256


def on_isle(yol) -> np.ndarray:
    """Kısa kenarı 256'ya getir, ortadan 256x256 kırp, [0,1] aralığına ölçekle -> 1x3x256x256."""
    img = ImageOps.exif_transpose(Image.open(yol)).convert("RGB")
    w, h = img.size
    s = BOYUT / min(w, h)
    img = img.resize((max(BOYUT, round(w * s)), max(BOYUT, round(h * s))), Image.BILINEAR)
    w, h = img.size
    l, t = (w - BOYUT) // 2, (h - BOYUT) // 2
    img = img.crop((l, t, l + BOYUT, t + BOYUT))
    x = np.asarray(img, dtype=np.float32) / 255.0
    return x.transpose(2, 0, 1)[None]
