"""Rapor 1.2.1 kullanım durumu (use-case) çizeneği: SVG üretir.

Çalıştırma: python kullanim_durumu.py  ->  kullanim_durumu.svg
PNG için (ek araç gerekmez, kurulu tarayıcı yeterli):
  msedge --headless --force-device-scale-factor=2 --window-size=890,1100 --screenshot=kullanim_durumu.png kullanim_durumu.svg
"""
import math
from pathlib import Path

W, H = 890, 1100
FONT = "Times New Roman"
out = []


def esc(s):
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


class UC:
    def __init__(self, x, y, text, rx=150, ry=27):
        self.x, self.y, self.rx, self.ry = x, y, rx, ry
        self.lines = text.split("\n")
        if len(self.lines) > 1:
            self.ry = max(ry, 34)

    def edge(self, tx, ty):
        dx, dy = tx - self.x, ty - self.y
        k = 1 / math.sqrt((dx / self.rx) ** 2 + (dy / self.ry) ** 2)
        return self.x + dx * k, self.y + dy * k

    def draw(self):
        out.append(f'<ellipse cx="{self.x}" cy="{self.y}" rx="{self.rx}" ry="{self.ry}" '
                   f'fill="#FFFFFF" stroke="#1F3A4D" stroke-width="1.6"/>')
        n = len(self.lines)
        for i, line in enumerate(self.lines):
            yy = self.y + (i - (n - 1) / 2) * 17 + 5
            out.append(f'<text x="{self.x}" y="{yy:.1f}" text-anchor="middle" font-size="15">{esc(line)}</text>')


class Actor:
    def __init__(self, x, y, name):
        self.x, self.y, self.name = x, y, name

    def anchor(self):
        return self.x, self.y + 10

    def draw(self):
        x, y = self.x, self.y
        out.append(f'<g stroke="#1F3A4D" stroke-width="2" fill="none">'
                   f'<circle cx="{x}" cy="{y - 30}" r="11" fill="#FFFFFF"/>'
                   f'<line x1="{x}" y1="{y - 19}" x2="{x}" y2="{y + 12}"/>'
                   f'<line x1="{x - 18}" y1="{y - 8}" x2="{x + 18}" y2="{y - 8}"/>'
                   f'<line x1="{x}" y1="{y + 12}" x2="{x - 15}" y2="{y + 36}"/>'
                   f'<line x1="{x}" y1="{y + 12}" x2="{x + 15}" y2="{y + 36}"/></g>')
        for i, line in enumerate(self.name.split("\n")):
            out.append(f'<text x="{x}" y="{y + 56 + i * 17}" text-anchor="middle" font-size="15" '
                       f'font-weight="bold">{esc(line)}</text>')


def assoc(actor, uc):
    ax, ay = actor.anchor()
    # Aktör çizgisi elipsin aktöre bakan ucuna bağlanır (komşu elipslerin içinden geçmesin).
    ex, ey = (uc.x - uc.rx, uc.y) if uc.x > ax else (uc.x + uc.rx, uc.y)
    sx = ax + (22 if ex > ax else -22)
    out.append(f'<line x1="{sx}" y1="{ay}" x2="{ex:.1f}" y2="{ey:.1f}" stroke="#1F3A4D" stroke-width="1.3"/>')


def dep(src, dst, label, lx=0, ly=0):
    """Kesikli bağımlılık oku: «include» için temel -> içerilen, «extend» için uzantı -> temel."""
    x1, y1 = src.edge(dst.x, dst.y)
    x2, y2 = dst.edge(src.x, src.y)
    out.append(f'<line x1="{x1:.1f}" y1="{y1:.1f}" x2="{x2:.1f}" y2="{y2:.1f}" stroke="#4A6274" '
               f'stroke-width="1.3" stroke-dasharray="6 4" marker-end="url(#ok)"/>')
    mx, my = (x1 + x2) / 2 + lx, (y1 + y2) / 2 + ly
    out.append(f'<text x="{mx:.1f}" y="{my:.1f}" text-anchor="middle" font-size="13" font-style="italic" '
               f'fill="#4A6274">«{label}»</text>')


def boundary(x, y, w, h, title):
    out.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="6" fill="#F6F9FB" stroke="#1F3A4D" '
               f'stroke-width="1.8"/>')
    out.append(f'<text x="{x + w / 2}" y="{y + 26}" text-anchor="middle" font-size="18" font-weight="bold">'
               f'{esc(title)}</text>')


# --- Telefon: FotoBul uygulaması (kullanım süreci) ---
boundary(100, 10, 690, 690, "FotoBul (Android telefon, internet gerekmez)")
kullanici = Actor(34, 270, "Kullanıcı")
android = Actor(845, 590, "Android\nsistemi")

izin = UC(235, 75, "Galeriye erişim izni ver", rx=115)
ara = UC(235, 175, "Türkçe istemle fotoğraf ara", rx=115)
detay = UC(235, 300, "Fotoğraf ayrıntısını görüntüle", rx=118)
kavram = UC(235, 400, "Kişisel kavram tanımla\n(ör. \"Karabaş\")", rx=115)
yonet = UC(235, 495, "Kişisel kavramları listele / sil", rx=118)
cozumle = UC(605, 85, "Sorguyu çözümle\n(ek, eş anlamlı, tarih)", rx=150)
eslestir = UC(605, 165, "Etiket indeksinde eşleştir\n(arama anında model çalışmaz)", rx=150)
kismen = UC(605, 240, "Kısmen eşleşenleri göster", rx=135)
bu_degil = UC(605, 308, "\"Bu değil\" geri bildirimi ver", rx=135)
onizle = UC(605, 376, "Örnek fotoğraf seç ve önizle", rx=135)
onay = UC(605, 450, "Onay turlarını yanıtla\n(\"Bunlar da X mi?\")", rx=135)
indeksle = UC(635, 600, "Galeriyi indeksle\n(ilk açılış, yeni fotoğraflar)", rx=135)
vektor = UC(265, 575, "Görüntü vektörü çıkar\n(MobileCLIP2-S0, ONNX)", rx=130)
etiket = UC(265, 655, "Kavram etiketlerini\nhesapla ve kaydet", rx=130)

# --- Bilgisayar: geliştirme ve test süreci ---
boundary(100, 725, 690, 365, "Geliştirme ve test ortamı (bilgisayar, Python)")
gelistirici = Actor(45, 890, "Geliştirici")
sozluk = UC(240, 790, "Türkçe kavram sözlüğünü hazırla", rx=125)
uret = UC(240, 875, "Sözlük modelini üret (sozluk.db)", rx=125)
dogrula = UC(240, 1010, "Sistemi doğrula", rx=95)
ogren = UC(615, 785, "Kavram vektörlerini öğren", rx=155, ry=25)
esik = UC(615, 848, "Kavrama özel eşik seç (dev bölümü)", rx=155, ry=25)
paketle = UC(615, 911, "Uygulamaya paketle", rx=130, ry=25)
olc = UC(615, 980, "Test kümesinde ölç (kesinlik, duyarlılık)", rx=160, ry=25)
emu = UC(615, 1045, "Emülatörde uçtan uca test et", rx=135, ry=25)

out.insert(0, f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" '
              f'font-family="{FONT}" fill="#10212C">'
              '<defs><marker id="ok" viewBox="0 0 10 10" refX="10" refY="5" markerWidth="9" markerHeight="9" '
              'orient="auto-start-reverse"><path d="M0,0 L10,5 L0,10" fill="none" stroke="#4A6274" '
              'stroke-width="1.5"/></marker></defs>'
              f'<rect width="{W}" height="{H}" fill="#FFFFFF"/>')

for uc in (izin, ara, detay, kavram, yonet):
    assoc(kullanici, uc)
assoc(android, indeksle)
dep(ara, cozumle, "include", 0, -8)
dep(ara, eslestir, "include", 0, -5)
dep(kismen, ara, "extend", -8, 18)
dep(bu_degil, detay, "extend", 0, -6)
dep(kavram, onizle, "include", 0, -6)
dep(onay, kavram, "extend", 0, 18)
dep(indeksle, vektor, "include", 0, -8)
dep(indeksle, etiket, "include", 0, 20)
for uc in (sozluk, uret, dogrula):
    assoc(gelistirici, uc)
dep(uret, ogren, "include", -16, -4)
dep(uret, esik, "include", 0, -5)
dep(uret, paketle, "include", 0, 18)
dep(dogrula, olc, "include", 0, -6)
dep(dogrula, emu, "include", 0, 18)

for uc in (izin, ara, detay, kavram, yonet, cozumle, eslestir, kismen, bu_degil, onizle, onay, indeksle, vektor,
           etiket, sozluk, uret, dogrula, ogren, esik, olc, paketle, emu):
    uc.draw()
for a in (kullanici, android, gelistirici):
    a.draw()
out.append("</svg>")

Path(__file__).with_name("kullanim_durumu.svg").write_text("\n".join(out), encoding="utf-8")
print("tamam")
