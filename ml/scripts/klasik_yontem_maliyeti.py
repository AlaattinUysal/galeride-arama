"""Klasik yöntemin (arama anında metin kodlayıcı) maliyeti: rapor 1.1.3 / 2.1.

PicQuery tarzı yöntemde her aramada CLIP metin kodlayıcı telefonda çalışır (Türkçe sorguda ayrıca çeviri gerekir).
Bu betik MobileCLIP2-S0 metin kodlayıcısını ONNX'e aktarır, boyutunu ve bilgisayardaki sorgu süresini ölçer; aynı
model telefondaki PerformansOlcumu testinde de kullanılır. Çeviri modeli dahil DEĞİLDİR: sonuç bir alt sınırdır.
Kullanım: ml/.venv/Scripts/python -I ml/scripts/klasik_yontem_maliyeti.py
"""
import time
from pathlib import Path

import numpy as np
import onnxruntime as ort
import open_clip
import torch

KOK = Path(__file__).resolve().parents[1]
SORGULAR = ["a dog in the snow", "sunset at the beach", "a child on a bicycle", "people having a picnic",
            "a black dog", "a person skiing", "a snowy mountain", "children playing in a park",
            "a man climbing a rock", "a swimming pool"]
TEKRAR = 20


class MetinKodlayici(torch.nn.Module):
    def __init__(self, model):
        super().__init__()
        self.model = model

    def forward(self, t):
        v = self.model.encode_text(t)
        return v / v.norm(dim=-1, keepdim=True)


def main():
    model, _, _ = open_clip.create_model_and_transforms("MobileCLIP2-S0", pretrained="dfndr2b")
    sarmal = MetinKodlayici(model.eval()).eval()
    tok = open_clip.get_tokenizer("MobileCLIP2-S0")
    jeton = tok(SORGULAR)
    yol = KOK / "models" / "clip_metin.onnx"
    with torch.no_grad():
        beklenen = sarmal(jeton[:1]).numpy()
        torch.onnx.export(sarmal, (jeton[:1],), str(yol), input_names=["jeton"], output_names=["vektor"],
                          opset_version=17, dynamo=False)
    ops = ort.SessionOptions()
    ops.intra_op_num_threads = 4
    t0 = time.perf_counter()
    s = ort.InferenceSession(str(yol), ops, providers=["CPUExecutionProvider"])
    yukleme = (time.perf_counter() - t0) * 1000
    kos = float((s.run(None, {"jeton": jeton[:1].numpy()})[0] * beklenen).sum())
    sure = []
    for _ in range(TEKRAR):
        for i in range(len(SORGULAR)):
            t0 = time.perf_counter()
            s.run(None, {"jeton": jeton[i:i + 1].numpy()})
            sure.append((time.perf_counter() - t0) * 1000)
    sure = np.array(sure)
    param = sum(p.numel() for n, p in model.named_parameters() if not n.startswith("visual.")) / 1e6
    out = [__doc__.split("\n")[0], "",
           f"Metin kodlayıcı: {param:.1f}M parametre, ONNX fp32 {yol.stat().st_size / 1e6:.1f} MB (görsel kodlayıcı "
           f"{(KOK / 'models' / 'clip_gorsel.onnx').stat().st_size / 1e6:.1f} MB)",
           f"PyTorch-ONNX kosinüs: {kos:.6f}",
           f"Bilgisayar, 4 iş parçacığı, {len(sure)} sorgu: ortanca {np.median(sure):.1f} ms, "
           f"%95 {np.percentile(sure, 95):.1f} ms; model yükleme {yukleme:.0f} ms",
           "Çeviri (Türkçe -> İngilizce) modeli dahil değildir."]
    (KOK / "sonuclar" / "klasik_yontem_maliyeti.txt").write_text("\n".join(out) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
