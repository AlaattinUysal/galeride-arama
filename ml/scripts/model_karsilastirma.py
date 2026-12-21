"""Görüntü modeli karşılaştırması: MobileCLIP2-S0 (şimdiki) vs daha büyük modeller (küçük ölçüm).

Soru: indekslemede daha büyük bir model kullanmak kavram tanıma doğruluğunu ne kadar artırır, telefona maliyeti ne?
Yöntem: test bölümünden örneklenen Flickr8k + COCO + Places fotoğraflarında, her model için kavram metin vektörleri
(aynı istemler, aynı 4 şablon) ile sıfır örnekli skorlar; kavram başına ortalama kesinlik (AP, eşikten bağımsız) ve
duyarlılık 0.5'teki kesinlik. Etiketler esik_secimi.yukle ile aynı (güçlü + zayıf, aynı maske).
Not: Telefondaki sistem öğrenilmiş vektör + kavrama özel eşik kullanır; burada modeller eşit koşulda (metin vektörü)
karşılaştırılır. Fark büyükse tüm boru hattı yeni modelle yeniden çalıştırılır.
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/model_karsilastirma.py [--n 1500] [--modeller MobileCLIP2-S0,MobileCLIP2-S2,MobileCLIP2-B]
"""
import argparse
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np
import open_clip
import pandas as pd
import torch
from PIL import Image

from esik_secimi import yukle
from kavram_vektorleri import SABLONLAR
from ortak import KOK

KLASOR = {"flickr": KOK / "data" / "flickr8k" / "Flicker8k_Dataset",
          "coco": KOK / "data" / "coco" / "val2017",
          "places": KOK / "data" / "places365" / "val_256"}


def ap_ve_p50(s, y):
    """Ortalama kesinlik ve duyarlılık 0.5'e ulaşıldığı noktadaki kesinlik."""
    o = np.argsort(-s, kind="stable")
    y = y[o]
    tp = np.cumsum(y)
    kes = tp / np.arange(1, len(y) + 1)
    ap = float((kes * y).sum() / max(y.sum(), 1))
    i = int(np.searchsorted(tp, np.ceil(0.5 * y.sum())))
    return ap, float(kes[min(i, len(kes) - 1)])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--n", type=int, default=1500, help="kaynak başına örnek fotoğraf (test bölümü)")
    ap.add_argument("--modeller", default="MobileCLIP2-S0,MobileCLIP2-S2,MobileCLIP2-B")
    a = ap.parse_args()
    torch.set_num_threads(8)

    df = pd.read_csv(KOK / "sozluk" / "kavramlar_v1.csv", keep_default_na=False)
    kokler, istemler, kat = list(df["kok"]), list(df["clip_istemi_en"]), df["kategori"].to_numpy()
    kaynaklar, _ = yukle(kokler)
    rng = np.random.default_rng(0)
    yollar, Y, M, onnx_v = [], [], [], []
    for k in kaynaklar:
        idx = np.where(k["bolum"] == "test")[0]
        idx = np.sort(rng.choice(idx, size=min(a.n, len(idx)), replace=False))
        yollar += [KLASOR[k["ad"]] / ad for ad in k["adlar"][idx]]
        Y.append(k["Y"][idx]); M.append(k["M"][idx]); onnx_v.append(k["V"][idx])
    Y, M, onnx_v = np.vstack(Y), np.vstack(M), np.vstack(onnx_v)
    print(f"{len(yollar)} fotoğraf, {len(kokler)} kavram", flush=True)

    out = [f"Görüntü modeli karşılaştırması | test bölümünden {len(yollar)} fotoğraf "
           f"(Flickr/COCO/Places, kaynak başına <= {a.n}), {len(kokler)} kavram, sıfır örnekli metin vektörleri", ""]
    sonuc = {}
    for ad in a.modeller.split(","):
        model, _, on = open_clip.create_model_and_transforms(ad, pretrained="dfndr2b")
        model.eval()
        tok = open_clip.get_tokenizer(ad)
        n_param = sum(p.numel() for p in model.visual.parameters()) / 1e6
        with torch.no_grad():
            T = []
            for ist in istemler:
                v = model.encode_text(tok([s.format(ist) for s in SABLONLAR]))
                v = v / v.norm(dim=-1, keepdim=True)
                v = v.mean(0)
                T.append((v / v.norm()).numpy())
            T = np.stack(T)
            V, t0 = [], time.perf_counter()
            for i in range(0, len(yollar), 32):
                x = torch.stack([on(Image.open(p).convert("RGB")) for p in yollar[i:i + 32]])
                v = model.encode_image(x)
                V.append((v / v.norm(dim=-1, keepdim=True)).numpy())
            sure = (time.perf_counter() - t0) / len(yollar) * 1000
            # tek görüntü, tek iş parçacığı gecikmesi (telefon için kaba gösterge)
            torch.set_num_threads(1)
            x1 = torch.stack([on(Image.open(yollar[0]).convert("RGB"))])
            model.encode_image(x1)
            t1 = time.perf_counter()
            for _ in range(5):
                model.encode_image(x1)
            tek = (time.perf_counter() - t1) / 5 * 1000
            torch.set_num_threads(8)
        V = np.vstack(V).astype(np.float32)
        np.savez(KOK / "models" / f"karsilastirma_{ad}.npz", yollar=np.array([str(p) for p in yollar]), V=V, T=T)
        if ad == "MobileCLIP2-S0":
            out.append(f"Akıl kontrolü: S0 torch ile telefondaki ONNX vektörleri ortalama kosinüs "
                       f"{float((V * onnx_v).sum(1).mean()):.4f}")
        S = V @ T.T
        aps, p50s = np.full(len(kokler), np.nan), np.full(len(kokler), np.nan)
        for j in range(len(kokler)):
            m = M[:, j]
            y = Y[m, j]
            if y.sum() >= 5 and (~y).sum() >= 5:
                aps[j], p50s[j] = ap_ve_p50(S[m, j], y)
        sonuc[ad] = dict(ap=aps, p50=p50s, param=n_param, sure=sure, tek=tek)
        print(f"{ad}: mAP {np.nanmean(aps):.3f}  {sure:.1f} ms/görüntü", flush=True)

    ortak = np.all([~np.isnan(r["ap"]) for r in sonuc.values()], axis=0)
    out.append(f"Ölçülebilen kavram (>= 5 olumlu, >= 5 olumsuz): {ortak.sum()}")
    out.append("")
    out.append(f"{'model':16s} {'görüntü param.':>14s} {'ms/görüntü (8 çekirdek, toplu)':>30s} "
               f"{'ms (1 çekirdek, tek)':>20s} {'mAP':>6s} {'R=0.5 kesinlik':>15s}")
    for ad, r in sonuc.items():
        out.append(f"{ad:16s} {r['param']:13.1f}M {r['sure']:30.1f} {r['tek']:20.1f} "
                   f"{np.mean(r['ap'][ortak]):6.3f} {np.mean(r['p50'][ortak]):15.3f}")
    out.append("")
    taban = sonuc[a.modeller.split(",")[0]]
    for ad, r in list(sonuc.items())[1:]:
        fark = r["ap"][ortak] - taban["ap"][ortak]
        out.append(f"{ad} - S0: AP farkı ort. {fark.mean():+.3f} | daha iyi (>+0.02) {int((fark > 0.02).sum())}, "
                   f"daha kötü (<-0.02) {int((fark < -0.02).sum())}, benzer {int((np.abs(fark) <= 0.02).sum())}")
        for c in sorted(set(kat[ortak])):
            mk = kat[ortak] == c
            out.append(f"    {c:10s} ({mk.sum():3d} kavram)  S0 {np.mean(taban['ap'][ortak][mk]):.3f} -> "
                       f"{np.mean(r['ap'][ortak][mk]):.3f}")
        j_s = np.where(ortak)[0]
        en = np.argsort(-fark)
        out.append("    en çok kazanan: " + ", ".join(f"{kokler[j_s[i]]} {fark[i]:+.2f}" for i in en[:12]))
        out.append("    en çok kaybeden: " + ", ".join(f"{kokler[j_s[i]]} {fark[i]:+.2f}" for i in en[::-1][:8]))
        out.append("")

    metin = "\n".join(out)
    (KOK / "sonuclar" / "model_karsilastirma.txt").write_text(metin, encoding="utf-8")
    print(metin)


if __name__ == "__main__":
    main()
