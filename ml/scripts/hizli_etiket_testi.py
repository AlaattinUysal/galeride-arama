"""Hızlı akıl sağlığı testi: ONNX görsel model + kavram vektörleri ile sıfır-atış etiketleme.

Telefondaki ön işleme birebir uygulanır (kısa kenar 256, ortadan kırp, /255).
Her kavram için en yüksek skorlu fotoğrafları, Flickr8k'nin ilk açıklamasıyla birlikte yazdırır;
ayrıca skor dağılımını özetler (eşik stratejisini seçmek için).

Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/hizli_etiket_testi.py ml/data/emulator_200 ml/data/flickr8k/Flickr8k.token.txt
"""
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np
import onnxruntime as ort
from PIL import Image

KOK = Path(__file__).resolve().parents[1]
BOYUT = 256


def on_isle(yol: Path) -> np.ndarray:
    img = Image.open(yol).convert("RGB")
    w, h = img.size
    s = BOYUT / min(w, h)
    img = img.resize((max(BOYUT, round(w * s)), max(BOYUT, round(h * s))), Image.BILINEAR)
    w, h = img.size
    l, t = (w - BOYUT) // 2, (h - BOYUT) // 2
    img = img.crop((l, t, l + BOYUT, t + BOYUT))
    x = np.asarray(img, dtype=np.float32) / 255.0
    return x.transpose(2, 0, 1)[None]


def main():
    klasor, token_dosyasi = Path(sys.argv[1]), Path(sys.argv[2])
    aciklama = defaultdict(list)
    for satir in token_dosyasi.read_text(encoding="utf-8").splitlines():
        if "\t" in satir:
            anahtar, metin = satir.split("\t", 1)
            aciklama[anahtar.split("#")[0]].append(metin)

    oturum = ort.InferenceSession(str(KOK / "models" / "clip_gorsel.onnx"), providers=["CPUExecutionProvider"])
    dosyalar = sorted(klasor.glob("*.jpg"))
    G = np.concatenate([oturum.run(None, {"goruntu": on_isle(f)})[0] for f in dosyalar])

    k = np.load(KOK / "models" / "kavram_vektorleri_v0.npz")
    kokler, K = list(k["kokler"]), k["vektorler"]
    S = G @ K.T  # [foto, kavram] kosinüs benzerliği

    print(f"{len(dosyalar)} fotoğraf, {len(kokler)} kavram")
    print(f"Ham skor: min {S.min():.3f}  medyan {np.median(S):.3f}  maks {S.max():.3f}")
    ilk = np.sort(S, axis=1)[:, ::-1]
    print(f"Fotoğraf başına en iyi skor: medyan {np.median(ilk[:, 0]):.3f}; "
          f"1. ile 2. arasındaki fark medyanı {np.median(ilk[:, 0] - ilk[:, 1]):.3f}")

    for kok in ["köpek", "kar", "sahil", "çocuk", "kalabalık", "bisiklet", "dağ", "kedi"]:
        j = kokler.index(kok)
        print(f"\n== {kok} ==")
        for i in np.argsort(-S[:, j])[:4]:
            ad = dosyalar[i].name
            print(f"  {S[i, j]:.3f}  {ad[:22]:22s}  {aciklama.get(ad, ['?'])[0][:70]}")

    print("\n== Rastgele 5 fotoğrafın ilk 3 etiketi ==")
    rng = np.random.default_rng(0)
    for i in rng.choice(len(dosyalar), 5, replace=False):
        en_iyi = np.argsort(-S[i])[:3]
        etiket = ", ".join(f"{kokler[j]} {S[i, j]:.2f}" for j in en_iyi)
        print(f"  {etiket:45s} | {aciklama.get(dosyalar[i].name, ['?'])[0][:60]}")


if __name__ == "__main__":
    main()
