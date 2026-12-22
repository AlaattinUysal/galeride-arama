# galeride-arama — FotoBul

**Türkçe İstem Kullanarak Galeride Fotoğraf Arama**
KTÜ Bilgisayar Mühendisliği — Mobil Programlama Dersi Dönem Projesi

Kullanıcı galerisindeki fotoğrafları Türkçe doğal dil ile ("sahilde gün batımı", "geçen yaz kedimle") cihaz üzerinde, internetsiz arar.

## Temel fikir

1. **Çevrimdışı (bilgisayarda, bir kez):** Türkçe kavram sözlüğü ("kedi", "gün batımı", "doğum günü pastası"…) hazırlanır; her kavramın metin vektörü CLIP metin kodlayıcısıyla hesaplanıp uygulamaya dosya olarak gömülür. Metin kodlayıcı uygulamaya girmez.
2. **Önceden indeksleme (telefonda, arka planda):** Her fotoğraf bir kez işlenir → CLIP görsel vektörü → kavram vektörleriyle benzerlik → Türkçe etiketler + skorlar; EXIF tarih/konum → Room veritabanı (ters indeks).
3. **Arama anında — hiçbir ML modeli çalışmaz:** Türkçe sorgu kural tabanlı işlenir (küçük harf, ek ayıklama, eş anlamlılar, tarih/konum ifadeleri) → indekste arama + saklı skorlarla sıralama.

## Repo yapısı ↔ Rapor bölümleri

| Klasör | İçerik | Rapor |
|---|---|---|
| `ml/` | Aday yöntem deneyleri, model dönüştürme (ONNX, int8), ölçüm betikleri | 1.1.1 – 1.1.3 |
| `ml/data/` | Veri setleri (repoya eklenmez) | 1.1.2 |
| `android/` | Kotlin + Jetpack Compose uygulaması | 1.2, 2 |
| `docs/diagrams/` | Use-case ve component diyagramları | 1.2.1 – 1.2.2 |
| `docs/rapor/` | Ön rapor ve final rapor | Tümü |

## Teknolojiler

**Android (`android/`)** — Kotlin 2.2, Jetpack Compose (Material 3), MVVM (ViewModel + StateFlow), elle kurulmuş `AppContainer`,
MediaStore, ExifInterface, WorkManager, Room (KSP), DataStore, Coil 3, ONNX Runtime Android. minSdk 26, targetSdk 36. AGP 8.13 / Gradle 8.14.3.

**Bilgisayar hazırlığı (`ml/`)** — Python 3.11, PyTorch, open_clip, ONNX / ONNX Runtime.
Model: **MobileCLIP2-S0** (`dfndr2b`) — görsel kodlayıcı 256×256 girdi, 512 boyutlu vektör, ONNX fp32 45.6 MB.

| Betik | Ne yapar |
|---|---|
| `ml/scripts/gorsel_model_disa_aktar.py` | Görsel kodlayıcıyı `ml/models/clip_gorsel.onnx` olarak dışa aktarır ve PyTorch ile karşılaştırarak doğrular |
| `ml/scripts/kavram_vektorleri.py` | `ml/sozluk/kavramlar_v1.csv` (403 kavram, rakip grupları) → kavram başına CLIP metin vektörü (istem topluluğu) |
| `ml/scripts/goruntu_vektorleri.py` | Bir klasördeki fotoğrafların görsel vektörleri (Flickr8k: kalibrasyon ve deneyler) |
| `ml/scripts/sozluk_db_olustur.py` | Kavramlar + kalibrasyon/eşikler + eş anlamlılar + üst kavramlar → `sozluk.db` (Room şemasından), assets'e kopyalar |
| `ml/scripts/etiket_kaynaklari.py` | Kavramları etiketli veri kümelerine eşler: COCO nesneleri ve Places365 sahneleri (güçlü), açıklamalar (zayıf) |
| `ml/scripts/esik_secimi.py` | Karma kalibrasyon + kavrama özel eşik seçimi (dev), v0 ile karşılaştırma (test) → `ml/sonuclar/esikler_v1.csv` |
| `ml/scripts/klasik_yontem_maliyeti.py` | Arama anında metin kodlayıcı çalıştıran klasik yöntemin boyut ve süre maliyeti |
| `ml/scripts/cihaz_olcumu.sh` | Bağlı cihazda indeksleme ve arama sürelerini ölçer (salt okunur) → `ml/sonuclar/cihaz_olcumu.txt` |
| `ml/scripts/kontrol_listesi.py` | Kullanıcı testlerinde bildirilen hataların emülatör fotoğraflarında otomatik kontrolü |
| `ml/scripts/esik_analizi.py` | Etiketleme yöntemlerini (ham eşik / kalibrasyon / kategori içi / softmax) Flickr8k'de karşılaştırır, eşikleri seçer |
| `ml/scripts/bilesik_sorgu_analizi.py` | Çok kavramlı sorgularda kategori içi kuralın etkisi (şimdiki / kuralsız / sorgu-duyarlı) |
| `ml/scripts/kalibrasyon_karsilastirma.py` | Kalibrasyon istatistiklerini karşılaştırır (ortalama-std / medyan-MAD / kırpılmış), eşikleri seçer |
| `ml/scripts/hizli_etiket_testi.py` | Bir klasör için kavram başına en iyi eşleşmeleri gösterir (akıl sağlığı testi) |

## Derleme ve çalıştırma

```bash
# Bilgisayar tarafı
python -m venv ml/.venv && ml/.venv/Scripts/pip install torch torchvision --index-url https://download.pytorch.org/whl/cpu
ml/.venv/Scripts/pip install open_clip_torch timm onnx onnxruntime onnxscript pandas pillow numpy
ml/.venv/Scripts/python -I ml/scripts/gorsel_model_disa_aktar.py
ml/.venv/Scripts/python -I ml/scripts/kavram_vektorleri.py
ml/.venv/Scripts/python -I ml/scripts/goruntu_vektorleri.py ml/data/flickr8k/Flicker8k_Dataset ml/models/flickr8k_vektorleri.npz
ml/.venv/Scripts/python -I ml/scripts/goruntu_vektorleri.py ml/data/coco/val2017 ml/models/coco_val_vektorleri.npz
ml/.venv/Scripts/python -I ml/scripts/goruntu_vektorleri.py ml/data/places365/val_256 ml/models/places_val_vektorleri.npz
ml/.venv/Scripts/python -I ml/scripts/esik_secimi.py            # eşikler + v0/v1 karşılaştırması
ml/.venv/Scripts/python -I ml/scripts/sozluk_db_olustur.py      # android/app/src/main/assets/ içine sozluk.db + clip_gorsel.onnx
ml/.venv/Scripts/python -I ml/scripts/kontrol_listesi.py

# Android (JAVA_HOME = Android Studio jbr)
cd android && ./gradlew assembleDebug testDebugUnitTest
```

Test cihazı: Pixel_7 emülatörü (Android 17 / API 37, x86_64, 6 GB RAM).
