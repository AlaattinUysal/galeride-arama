"""Rapor 1.2.2 bileşen (component) çizeneği: SVG üretir. PNG: kullanim_durumu.py'deki msedge komutu, pencere 900,1062."""
from pathlib import Path

W, H = 900, 1062
o = []


def esc(s):
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def yazi(x, y, s, boy=14, kalin=False, hiza="middle", renk="#10212C", egik=False):
    o.append(f'<text x="{x}" y="{y}" text-anchor="{hiza}" font-size="{boy}" fill="{renk}"'
             f'{" font-weight=" + chr(34) + "bold" + chr(34) if kalin else ""}'
             f'{" font-style=" + chr(34) + "italic" + chr(34) if egik else ""}>{esc(s)}</text>')


def paket(x, y, w, h, ad, dolgu="#F6F9FB"):
    o.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="6" fill="{dolgu}" stroke="#8AA3B3" stroke-width="1.4"/>')
    yazi(x + 14, y + 22, ad, 15, True, "start")


def bilesen(x, y, w, h, ad, *alt):
    o.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" fill="#FFFFFF" stroke="#1F3A4D" stroke-width="1.6"/>')
    ix, iy = x + w - 24, y + 7
    o.append(f'<g fill="#FFFFFF" stroke="#1F3A4D" stroke-width="1.1"><rect x="{ix}" y="{iy}" width="15" height="13"/>'
             f'<rect x="{ix - 4}" y="{iy + 2}" width="8" height="3.5"/><rect x="{ix - 4}" y="{iy + 7.5}" width="8" height="3.5"/></g>')
    bas = y + h / 2 - (len(alt) * 17) / 2 + 5
    yazi(x + w / 2 - (10 if len(ad) > 22 else 0), bas, ad, 15, True)
    for i, a in enumerate(alt):
        yazi(x + w / 2, bas + 18 + i * 17, a, 13, renk="#3C5363")


def depo(x, y, w, h, ad, *alt):
    o.append(f'<path d="M{x},{y + 10} v{h - 20} a{w / 2},10 0 0 0 {w},0 v-{h - 20}" fill="#EAF2F7" stroke="#1F3A4D" stroke-width="1.6"/>'
             f'<ellipse cx="{x + w / 2}" cy="{y + 10}" rx="{w / 2}" ry="10" fill="#EAF2F7" stroke="#1F3A4D" stroke-width="1.6"/>')
    yazi(x + w / 2, y + 42, ad, 15, True)
    for i, a in enumerate(alt):
        yazi(x + w / 2, y + 60 + i * 17, a, 13, renk="#3C5363")


def ok(noktalar, etiket="", ex=0, ey=0, hiza="middle"):
    o.append(f'<polyline points="{" ".join(f"{x},{y}" for x, y in noktalar)}" fill="none" stroke="#4A6274" '
             'stroke-width="1.4" stroke-dasharray="6 4" marker-end="url(#ok)"/>')
    if etiket:
        yazi(ex, ey, etiket, 13, hiza=hiza, renk="#4A6274", egik=True)


def sutun(x, y0, ilk, digerleri, adim=84, h=64):
    """Üstte yönetici bileşen; altındakilere soldaki ortak hattan bağımlılık okları."""
    bilesen(x + 34, y0, 226, h, *ilk)
    for i, d in enumerate(digerleri):
        y = y0 + (i + 1) * adim
        bilesen(x + 34, y, 226, h, *d)
        ok([(x + 34, y0 + h / 2), (x + 15, y0 + h / 2), (x + 15, y + h / 2), (x + 34, y + h / 2)])


# Telefon
paket(5, 5, 890, 835, "FotoBul (Android telefon: Kotlin, minSdk 26)")
paket(17, 38, 866, 112, "Arayüz: Jetpack Compose, Navigation, ViewModel + StateFlow, Coil", "#FFFFFF")
bilesen(51, 72, 226, 66, "Arama ekranı", "sonuçlar, öneriler")
bilesen(337, 72, 226, 66, "Fotoğraf ayrıntısı", "\"değil\" geri bildirimi")
bilesen(623, 72, 226, 66, "Kavram ekranları", "örnek seçimi, onay turları")

paket(17, 200, 272, 452, "İndeksleme (bir kez)", "#FFFFFF")
sutun(17, 235, ("IndexWorker", "WorkManager"),
      [("GalleryRepository", "MediaStore, EXIF"), ("ImagePreprocessor", "256×256 piksel"),
       ("ClipImageEncoder", "ONNX Runtime"), ("ConceptTagger", "iç çarpım, z skoru")])
paket(314, 200, 272, 452, "Arama (modelsiz)", "#FFFFFF")
sutun(314, 235, ("SearchRepository", "SQL + iç çarpım, model yok"),
      [("QueryParser", "Türkçe sorgu çözümleme"), ("SuffixMatcher", "ek çözümleme"),
       ("DateExpressionParser", "\"geçen yaz\" vb."), ("CategoryRule", "rakip kavram kuralı")])
paket(611, 200, 272, 210, "Kişisel kavramlar", "#FFFFFF")
sutun(611, 235, ("PersonalConceptRepository", "oluştur, önizle, sil, reddet"),
      [("PersonalConceptMath", "örnek ortalaması, rakip")])
paket(611, 470, 272, 182, "Sözlük erişimi", "#FFFFFF")
bilesen(645, 520, 226, 100, "DictionaryRepository", "indeksleme, arama ve", "kişisel kavramlara", "kavramları verir")

paket(17, 690, 866, 138, "Veri", "#FFFFFF")
depo(35, 716, 236, 100, "clip_gorsel.onnx", "MobileCLIP2-S0 görsel", "kodlayıcı, 45,6 MB")
depo(332, 716, 236, 100, "fotobul_indeks.db (Room)", "fotoğraf, etiket, vektör,", "kişisel kavram, ret")
depo(629, 716, 236, 100, "sozluk.db (Room)", "403 kavram: vektör, eşik,", "rakip grubu; eş anlamlılar")

ok([(190, 138), (190, 235)], "başlat", 198, 185, "start")
ok([(240, 138), (240, 172), (505, 172), (505, 235)], "arama", 340, 167)
ok([(530, 138), (530, 172), (780, 172), (780, 235)], "\"değil\"", 640, 167)
ok([(825, 138), (825, 235)], "yönet", 833, 185, "start")
ok([(277, 519), (283, 519), (283, 672), (200, 672), (200, 718)], "model", 192, 684, "end")
ok([(277, 267), (301, 267), (301, 704), (360, 704), (360, 718)], "yaz", 330, 684)
ok([(574, 260), (592, 260), (592, 672), (430, 672), (430, 717)], "oku", 440, 684, "start")
ok([(840, 299), (840, 312), (877, 312), (877, 440), (602, 440), (602, 700), (530, 700), (530, 718)], "yaz", 622, 684)
ok([(574, 278), (598, 278), (598, 455), (758, 455), (758, 520)])
ok([(758, 620), (758, 717)], "oku", 766, 684, "start")

# Bilgisayar
paket(5, 890, 890, 165, "")
yazi(450, 914, "Hazırlık ve test ortamı (bilgisayar: Python, PyTorch, ONNX)", 15, True)
for i, b_ in enumerate([("Model aktarma", "görsel kodlayıcı", "PyTorch → ONNX"),
                        ("Veri setleri", "Flickr8k, COCO,", "Places365"),
                        ("Kavram öğrenme", "metin + etiketli", "fotoğraf"),
                        ("Eşik seçimi", "dev'de seçim,", "test'te ölçüm"),
                        ("Sözlük üretimi", "CSV + vektör", "+ eşik")]):
    bilesen(17 + i * 175, 930, 163, 110, *b_)
for i in (1, 2, 3):
    ok([(180 + i * 175, 985), (192 + i * 175, 985)])
ok([(98, 930), (98, 815)], "pakete eklenir", 108, 865, "start")
ok([(798, 930), (798, 815)], "pakete eklenir", 788, 865, "end")

bas = (f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" '
       'font-family="Times New Roman"><defs><marker id="ok" viewBox="0 0 10 10" refX="10" refY="5" markerWidth="8" '
       'markerHeight="8" orient="auto"><path d="M0,0 L10,5 L0,10" fill="none" stroke="#4A6274" stroke-width="1.5"/>'
       f'</marker></defs><rect width="{W}" height="{H}" fill="#FFFFFF"/>')
Path(__file__).with_name("bilesen.svg").write_text(bas + "\n".join(o) + "</svg>", encoding="utf-8")
