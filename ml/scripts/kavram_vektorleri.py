"""Türkçe kavram sözlüğündeki her kavram için CLIP metin vektörü hesaplar (bilgisayarda, bir kez).

Telefon bu vektörleri hazır alır; metin modeli uygulamaya hiç girmez (Tasarım B).

Girdi : ml/sozluk/kavramlar_v1.csv  (id, kok, kategori, grup, clip_istemi_en)
Çıktı : ml/models/kavram_vektorleri_v1.npz  (ids, kokler, kategoriler, gruplar, vektorler[N,512] float32, L2-normalize)
        "grup": yalnızca birbirini dışlayan kavramlar aynı rakip grubundadır (boş = rakipsiz).

Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/kavram_vektorleri.py [--csv ...] [--cikti ...]
"""
import argparse
from pathlib import Path

import numpy as np
import open_clip
import pandas as pd
import torch

KOK = Path(__file__).resolve().parents[1]
MODEL_ADI = "MobileCLIP2-S0"
AGIRLIK = "dfndr2b"

# İstem şablonları: her kavram birkaç cümleyle modele verilir, vektörlerin ortalaması alınır.
# (CLIP literatüründe "prompt ensembling" olarak geçer; tek şablona göre daha kararlıdır.)
SABLONLAR = [
    "a photo of {}.",
    "a close-up photo of {}.",
    "a photo showing {}.",
    "a phone camera photo of {}.",
]


def kavram_vektorleri(model, tokenizer, istemler):
    vektorler = []
    with torch.no_grad():
        for istem in istemler:
            cumleler = [s.format(istem) for s in SABLONLAR]
            v = model.encode_text(tokenizer(cumleler))
            v = v / v.norm(dim=-1, keepdim=True)
            ort = v.mean(dim=0)
            vektorler.append((ort / ort.norm()).numpy())
    return np.stack(vektorler).astype(np.float32)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--csv", default=str(KOK / "sozluk" / "kavramlar_v1.csv"))
    ap.add_argument("--cikti", default=str(KOK / "models" / "kavram_vektorleri_v1.npz"))
    a = ap.parse_args()

    df = pd.read_csv(a.csv, keep_default_na=False)
    if "grup" not in df:
        df["grup"] = ""
    model, _, _ = open_clip.create_model_and_transforms(MODEL_ADI, pretrained=AGIRLIK)
    model.eval()
    tokenizer = open_clip.get_tokenizer(MODEL_ADI)

    v = kavram_vektorleri(model, tokenizer, df["clip_istemi_en"].tolist())
    Path(a.cikti).parent.mkdir(parents=True, exist_ok=True)
    np.savez(
        a.cikti,
        ids=df["id"].to_numpy(),
        kokler=df["kok"].to_numpy(dtype=str),
        kategoriler=df["kategori"].to_numpy(dtype=str),
        gruplar=df["grup"].to_numpy(dtype=str),
        vektorler=v,
    )
    print(f"{len(df)} kavram -> {a.cikti}  şekil={v.shape}")

    # Hızlı akıl sağlığı kontrolü: birbirine en çok benzeyen kavramlar mantıklı mı?
    s = v @ v.T
    np.fill_diagonal(s, -1)
    for kok in ["kedi", "simit", "çay", "yayla", "vapur", "tahta", "deniz", "lahmacun", "kum", "kangal"]:
        i = int(np.where(df["kok"] == kok)[0][0])
        en_yakin = np.argsort(-s[i])[:3]
        print(f"  {kok:8s} -> " + ", ".join(f"{df['kok'][j]} ({s[i, j]:.2f})" for j in en_yakin))


if __name__ == "__main__":
    main()
