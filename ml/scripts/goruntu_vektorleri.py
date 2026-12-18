"""Bir klasördeki tüm görüntülerin CLIP görsel vektörlerini ONNX modelle hesaplar.

Kalibrasyon (kavram başına skor dağılımı) ve değerlendirme deneyleri bu dosyayı kullanır.
Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/goruntu_vektorleri.py <klasor> <cikti.npz> [is_parcacigi]
  (iki klasör aynı anda işlenecekse her birine çekirdeklerin yarısı verilir)
"""
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np
import onnxruntime as ort

from ortak import KOK, on_isle


def main():
    klasor, cikti = Path(sys.argv[1]), Path(sys.argv[2])
    dosyalar = sorted(p for p in klasor.iterdir() if p.suffix.lower() in {".jpg", ".jpeg", ".png"})
    secenek = ort.SessionOptions()
    if len(sys.argv) > 3:
        secenek.intra_op_num_threads = int(sys.argv[3])
    oturum = ort.InferenceSession(str(KOK / "models" / "clip_gorsel.onnx"), secenek, providers=["CPUExecutionProvider"])
    vektorler, t0 = [], time.perf_counter()
    for i, f in enumerate(dosyalar, 1):
        vektorler.append(oturum.run(None, {"goruntu": on_isle(f)})[0][0])
        if i % 2000 == 0:
            print(f"{i}/{len(dosyalar)}  {(time.perf_counter() - t0) / i * 1000:.1f} ms/görüntü", flush=True)
    np.savez(cikti, adlar=np.array([f.name for f in dosyalar]), vektorler=np.stack(vektorler).astype(np.float32))
    print(f"Bitti: {len(dosyalar)} görüntü -> {cikti}")


if __name__ == "__main__":
    main()
