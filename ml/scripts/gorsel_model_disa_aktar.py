"""MobileCLIP2 görsel kodlayıcısını ONNX'e dışa aktarır ve doğrular.

Çıktılar (ml/models/):
  clip_gorsel.onnx        - görsel kodlayıcı (girdi: 1x3xHxW float32, çıktı: L2-normalize vektör)
  clip_gorsel_meta.json   - ön işleme parametreleri (boyut, ortalama, std) -> Android tarafı bunu okur

Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/gorsel_model_disa_aktar.py
"""
import json
import time
from pathlib import Path

import numpy as np
import onnxruntime as ort
import open_clip
import torch

MODEL_ADI = "MobileCLIP2-S0"
AGIRLIK = "dfndr2b"
CIKTI = Path(__file__).resolve().parents[1] / "models"


class GorselKodlayici(torch.nn.Module):
    """encode_image + L2 normalizasyon; telefonda ek işlem gerekmesin."""

    def __init__(self, model):
        super().__init__()
        self.model = model

    def forward(self, x):
        v = self.model.encode_image(x)
        return v / v.norm(dim=-1, keepdim=True)


def yeniden_parametrele(model):
    """MobileOne/FastViT bloklarını çıkarım için tek dala indirger (daha hızlı, daha küçük)."""
    try:
        from timm.utils.model import reparameterize_model

        return reparameterize_model(model)
    except Exception as e:  # yoksa olduğu gibi devam et
        print("Uyarı: yeniden parametreleme yapılamadı:", e)
        return model


def main():
    CIKTI.mkdir(parents=True, exist_ok=True)
    model, _, preprocess = open_clip.create_model_and_transforms(MODEL_ADI, pretrained=AGIRLIK)
    model.eval()
    model = yeniden_parametrele(model)

    cfg = model.visual.preprocess_cfg if hasattr(model.visual, "preprocess_cfg") else {}
    boyut = model.visual.image_size
    boyut = boyut[0] if isinstance(boyut, (tuple, list)) else int(boyut)
    meta = {
        "model": MODEL_ADI,
        "agirlik": AGIRLIK,
        "girdi_boyutu": boyut,
        "ortalama": list(cfg.get("mean", (0.0, 0.0, 0.0))),
        "std": list(cfg.get("std", (1.0, 1.0, 1.0))),
        "yeniden_boyutlandirma": "kisa kenar -> girdi_boyutu, ortadan kirp",
    }
    print("Ön işleme:", preprocess)
    print("Meta:", meta)

    sarmal = GorselKodlayici(model).eval()
    ornek = torch.randn(1, 3, boyut, boyut)
    with torch.no_grad():
        torch_cikti = sarmal(ornek).numpy()
    meta["vektor_boyutu"] = int(torch_cikti.shape[-1])

    yol = CIKTI / "clip_gorsel.onnx"
    torch.onnx.export(
        sarmal,
        (ornek,),
        str(yol),
        input_names=["goruntu"],
        output_names=["vektor"],
        opset_version=17,
        dynamo=False,
    )
    (CIKTI / "clip_gorsel_meta.json").write_text(json.dumps(meta, indent=2, ensure_ascii=False))

    # Doğrulama: ONNX çıktısı PyTorch ile aynı mı, ne kadar sürüyor?
    oturum = ort.InferenceSession(str(yol), providers=["CPUExecutionProvider"])
    onnx_cikti = oturum.run(None, {"goruntu": ornek.numpy()})[0]
    benzerlik = float((torch_cikti * onnx_cikti).sum())
    t0 = time.perf_counter()
    for _ in range(10):
        oturum.run(None, {"goruntu": ornek.numpy()})
    ms = (time.perf_counter() - t0) / 10 * 1000

    print(f"ONNX: {yol} ({yol.stat().st_size / 1e6:.1f} MB)")
    print(f"PyTorch-ONNX kosinüs benzerliği: {benzerlik:.6f}")
    print(f"Bilgisayar CPU süresi: {ms:.1f} ms / görüntü")
    print(f"Vektör boyutu: {meta['vektor_boyutu']}")


if __name__ == "__main__":
    main()
