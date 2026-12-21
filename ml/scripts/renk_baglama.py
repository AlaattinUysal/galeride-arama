"""Renk + nesne bağlama: "kırmızı araba" sorgusunda rengi nesneye bağlamak için hazır vektörler.

Sorun: etiket tabanlı dizinde "kırmızı" ve "araba" ayrı etiketlerdir; kırmızı tişörtlü biri ile beyaz
bir araba olan fotoğraf da ikisini birden taşır. Rengi nesneye bağlamak için arama anında dil modeli
çalıştırmak hocanın kriterine (b) aykırıdır.

Çözüm: her (renk, nesne) çifti için "a red car" gibi bir metin vektörü BİLGİSAYARDA bir kez hesaplanır ve
sözlüğe konur. Arama anında yalnızca fotoğrafın saklı vektörüyle iç çarpım yapılır (model çalışmaz):
bir fotoğraf "kırmızı araba" için kesin eşleşme sayılırsa, "a red car" skoru aynı nesnenin diğer renk
vektörlerinin en iyisinden en fazla DELTA geride olmalıdır (renkler kendi aralarında rakip grubudur).

Ölçüm: açıklamasında "<renk> <nesne>" geçen Flickr8k ve COCO val fotoğrafları (ör. "a black dog");
DELTA dev bölümünde F0.5'e göre seçilir, test bölümünde raporlanır. Emülatör fotoğrafları dışarıda.

Sonuç: renk+nesne vektörleri, fotoğraf geneli renkten daha iyi değildi (bkz. çıktı); telefon bu yüzden
sözlükteki renk kavramlarıyla "baskın renk" kuralını kullanır. Kural ve fark dev bölümünde seçilir.

Çıktı: sonuclar/renk_baglama.txt, models/renk_kurali.json (sozluk_db_olustur.py meta tablosuna yazar)

Kullanım:
  ml/.venv/Scripts/python -I ml/scripts/renk_baglama.py
"""
import json
import re
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np
import open_clip
import pandas as pd

import etiket_kaynaklari as ek
from esik_secimi import bolum, emulator_adlari
from kavram_vektorleri import AGIRLIK, MODEL_ADI, kavram_vektorleri
from ortak import KOK

# Türkçe kök -> İngilizce ad (istem) ve açıklamalardaki karşılıkları
RENKLER = {
    "kırmızı": ("red", ["red"]), "beyaz": ("white", ["white"]), "siyah": ("black", ["black"]),
    "mavi": ("blue", ["blue"]), "yeşil": ("green", ["green"]), "sarı": ("yellow", ["yellow"]),
    "kahverengi": ("brown", ["brown"]), "turuncu": ("orange", ["orange"]), "pembe": ("pink", ["pink"]),
    "mor": ("purple", ["purple"]), "gri": ("gray", ["gray", "grey"]),
}
NESNELER = {
    "araba": ("car", ["car", "cars"]), "köpek": ("dog", ["dog", "dogs", "puppy"]), "kedi": ("cat", ["cat", "cats"]),
    "at": ("horse", ["horse", "horses"]), "kuş": ("bird", ["bird", "birds"]),
    "bisiklet": ("bicycle", ["bicycle", "bicycles", "bike", "bikes"]),
    "motosiklet": ("motorcycle", ["motorcycle", "motorcycles", "motorbike"]), "tekne": ("boat", ["boat", "boats", "kayak", "canoe"]),
    "otobüs": ("bus", ["bus", "buses"]), "kamyon": ("truck", ["truck", "trucks"]), "tren": ("train", ["train", "trains"]),
    "uçak": ("airplane", ["airplane", "plane", "jet"]), "balon": ("balloon", ["balloon", "balloons"]),
    "şemsiye": ("umbrella", ["umbrella", "umbrellas"]), "çanta": ("bag", ["bag", "bags", "backpack", "purse"]),
    "şapka": ("hat", ["hat", "hats", "cap"]), "mont": ("jacket", ["jacket", "jackets", "coat"]),
    "elbise": ("dress", ["dress", "dresses"]), "kask": ("helmet", ["helmet", "helmets"]),
    "top": ("ball", ["ball", "balls"]), "çiçek": ("flower", ["flower", "flowers"]),
    "bina": ("building", ["building", "buildings"]), "kapı": ("door", ["door", "doors"]),
    "ev": ("house", ["house", "houses"]), "sandalye": ("chair", ["chair", "chairs"]),
    "koltuk": ("sofa", ["sofa", "couch"]), "bayrak": ("flag", ["flag", "flags"]),
    "kaykay": ("skateboard", ["skateboard", "skateboards"]), "ayakkabı": ("shoes", ["shoes", "sneakers", "boots"]),
    "bank": ("bench", ["bench", "benches"]),
}
DELTA_IZGARA = [0.0, 0.005, 0.01, 0.015, 0.02, 0.03]
ALFA_IZGARA = [0.0, 0.5, 1.0, 2.0, 4.0, 8.0, 16.0]
BETA = 0.5


def dogru_renkler(aciklamalar):
    """Açıklamalardan nesne -> {renk} (ör. "a black and white dog" -> köpek: siyah, beyaz)."""
    renk_kelime = {w: r for r, (_, ws) in RENKLER.items() for w in ws}
    nesne_kelime = {w: n for n, (_, ws) in NESNELER.items() for w in ws}
    rk = "|".join(renk_kelime)
    desen = re.compile(rf"\b({rk})(?: and ({rk}))? ({'|'.join(nesne_kelime)})\b")
    sonuc = defaultdict(set)
    for c in aciklamalar:
        for m in desen.finditer(c):
            n = nesne_kelime[m.group(3)]
            sonuc[n].add(renk_kelime[m.group(1)])
            if m.group(2):
                sonuc[n].add(renk_kelime[m.group(2)])
    return sonuc


def olc(V, gercek, renk_sira, nesne_sira, W, delta):
    """gercek: [(foto_indeksi, nesne, {renk})]. Her (foto, nesne, hedef renk) bir sorgudur."""
    def kabul_fn(i, n):
        s = W[nesne_sira[n]] @ V[i]          # bu nesnenin tüm renk vektörleri
        return s >= s.max() - delta
    return olc_kural(gercek, renk_sira, kabul_fn)


def olc_kural(gercek, renk_sira, kabul_fn):
    """kabul_fn(foto, nesne) -> renk başına kabul (bool dizisi, renk_sira düzeninde)."""
    tp = fp = fn = 0
    for i, n, rs in gercek:
        kabul = kabul_fn(i, n)
        for r, ri in renk_sira.items():
            if kabul[ri] and r in rs:
                tp += 1
            elif kabul[ri]:
                fp += 1
            elif r in rs:
                fn += 1
    p = tp / max(tp + fp, 1)
    r = tp / max(tp + fn, 1)
    f = (1 + BETA**2) * p * r / max(BETA**2 * p + r, 1e-9)
    return p, r, f, tp, fp, fn


def main():
    kv = pd.read_csv(KOK / "sozluk" / "kavramlar_v1.csv", keep_default_na=False)
    kid = dict(zip(kv["kok"], kv["id"]))
    eksik = [k for k in list(RENKLER) + list(NESNELER) if k not in kid]
    if eksik:
        raise SystemExit(f"Sözlükte olmayan kökler: {eksik}")

    model, _, _ = open_clip.create_model_and_transforms(MODEL_ADI, pretrained=AGIRLIK)
    model.eval()
    tok = open_clip.get_tokenizer(MODEL_ADI)
    renkler, nesneler = list(RENKLER), list(NESNELER)
    istemler = [f"a {RENKLER[r][0]} {NESNELER[n][0]}" for n in nesneler for r in renkler]
    vek = kavram_vektorleri(model, tok, istemler)                        # [nesne*renk, 512]
    W = vek.reshape(len(nesneler), len(renkler), -1)
    renk_sira = {r: i for i, r in enumerate(renkler)}
    nesne_sira = {n: j for j, n in enumerate(nesneler)}

    # Ölçüm verisi: Flickr8k + COCO val açıklamaları
    emu = emulator_adlari()
    kume = {"dev": [], "test": []}
    Vs = []
    f = np.load(KOK / "models" / "flickr8k_vektorleri.npz")
    cap = ek.flickr_aciklamalar(KOK / "data" / "flickr8k" / "Flickr8k.token.txt")
    c = np.load(KOK / "models" / "coco_val_vektorleri.npz")
    cc = defaultdict(list)
    co = json.loads((KOK / "data" / "coco" / "annotations" / "captions_val2017.json").read_text(encoding="utf-8"))
    idad = {im["id"]: im["file_name"] for im in co["images"]}
    for a in co["annotations"]:
        cc[idad[a["image_id"]]].append(a["caption"].lower())
    ofset = 0
    for adlar, V, aciklama in [(f["adlar"], f["vektorler"], cap), (c["adlar"], c["vektorler"], cc)]:
        for i, ad in enumerate(adlar):
            b = bolum(str(ad))
            if ad in emu or b == "ref":
                continue
            for n, rs in dogru_renkler(aciklama.get(str(ad), [])).items():
                kume[b].append((ofset + i, n, rs))
        Vs.append(V)
        ofset += len(adlar)
    V = np.concatenate(Vs)

    # Fotoğraf geneli renk vektörleri ("something red" kavramları): bağlamasız karşılaştırma ve birleşim için
    kvv = np.load(KOK / "models" / "kavram_vektorleri_v1.npz")
    kk = list(kvv["kokler"])
    R = np.stack([kvv["vektorler"][kk.index(r)] for r in renkler])

    def sec(Wx, olcek=1.0):
        """dev'de en iyi DELTA (F0.5)."""
        en = max(DELTA_IZGARA, key=lambda d: olc(V, kume["dev"], renk_sira, nesne_sira, Wx, d * olcek)[2])
        return en * olcek

    satirlar = [f"Renk-nesne bağlama: {len(nesneler)} nesne x {len(renkler)} renk = {len(istemler)} hazır vektör",
                f"Ölçüm sorguları (foto, nesne): dev {len(kume['dev'])}, test {len(kume['test'])}",
                "Her (foto, nesne) için 11 rengin her biri ayrı sorgu; doğru = açıklamada o renkle geçen nesne.",
                f"Şans düzeyi (rastgele tek renk) kesinlik ~ {1 / len(renkler):.2f}",
                "Birleşik skor: s(\"a red car\") + ALFA * s(\"something red\"); telefonda tek vektör (W + ALFA*R) ile iç çarpım.", ""]
    en_iyi = None
    for alfa in ALFA_IZGARA:
        Wa = W + alfa * R[None]
        d = sec(Wa, 1 + alfa)
        p, r, fs, *_ = olc(V, kume["dev"], renk_sira, nesne_sira, Wa, d)
        satirlar.append(f"  dev ALFA={alfa:<4} DELTA={d:<6.4f} kesinlik {p:.3f} duyarlılık {r:.3f} F0.5 {fs:.3f}")
        if en_iyi is None or fs > en_iyi[2]:
            en_iyi = (alfa, d, fs)
    alfa, d, _ = en_iyi
    Wa = W + alfa * R[None]
    p, r, fs, tp, fp, fn = olc(V, kume["test"], renk_sira, nesne_sira, Wa, d)
    W0 = np.repeat(R[None], len(nesneler), axis=0)
    d0 = sec(W0)
    p0, r0, f0, *_ = olc(V, kume["test"], renk_sira, nesne_sira, W0, d0)
    d1 = sec(W)
    p1, r1, f1, *_ = olc(V, kume["test"], renk_sira, nesne_sira, W, d1)
    satirlar += ["", f"Seçilen ALFA={alfa}, DELTA={d:.4f} (dev F0.5)", "TEST:",
                 f"  bağlamasız (yalnız fotoğraf geneli renk)  kesinlik {p0:.3f} duyarlılık {r0:.3f} F0.5 {f0:.3f}",
                 f"  yalnız renk+nesne vektörü                 kesinlik {p1:.3f} duyarlılık {r1:.3f} F0.5 {f1:.3f}",
                 f"  birleşik (SEÇİLEN)                        kesinlik {p:.3f} duyarlılık {r:.3f} F0.5 {fs:.3f} (tp {tp}, fp {fp}, fn {fn})",
                 "Not: açıklamalar her rengi saymaz (\"siyah-beyaz köpek\" bazen yalnız \"siyah\" yazılır); "
                 "kesinlik gerçekte daha yüksektir.", "", "Nesne başına test, birleşik (en az 20 sorgu):"]
    for n in nesneler:
        alt = [g for g in kume["test"] if g[1] == n]
        if len(alt) >= 20:
            pn, rn, *_ = olc(V, alt, renk_sira, nesne_sira, Wa, d)
            satirlar.append(f"  {n:12s} {len(alt):5d} sorgu  kesinlik {pn:.2f} duyarlılık {rn:.2f}")
    # Telefonda kullanılacak kural: sözlükteki (öğrenilmiş) renk kavramları ile
    #   eşik: renk etiketi kendi eşiğini geçerse (bağlamasız, normal etiketleme)
    #   baskın-ham / baskın-z: istenen renk fotoğrafın en baskın rengi (ham skor ya da kalibre z ile)
    kl = np.load(KOK / "models" / "kavram_vektorleri_v1_ogrenilmis.npz")
    es = pd.read_csv(KOK / "sonuclar" / "esikler_v1.csv", keep_default_na=False).set_index("kok")
    kkl = list(kl["kokler"])
    RL = np.stack([kl["vektorler"][kkl.index(r)] for r in renkler])
    mu = np.array([es.at[r, "merkez"] for r in renkler])
    sd = np.array([es.at[r, "olcek"] for r in renkler])
    tz = np.array([es.at[r, "minZ"] for r in renkler])
    ts = np.array([es.at[r, "minScore"] for r in renkler])
    SL = V @ RL.T
    ZL = (SL - mu) / sd

    def baskin(M, dd):
        return lambda i, n: M[i] >= M[i].max() - dd

    adaylar = {"eşik (bağlamasız)": (lambda i, n: (ZL[i] >= tz) & (SL[i] >= ts), None)}
    for olcut, M, izgara in [("ham", SL, DELTA_IZGARA), ("z", ZL, [0.0, 0.25, 0.5, 0.75, 1.0])]:
        en = max(izgara, key=lambda dd: olc_kural(kume["dev"], renk_sira, baskin(M, dd))[2])
        adaylar[f"baskın-{olcut}"] = (baskin(M, en), (olcut, en))
    satirlar += ["", "TELEFONDAKİ KURAL (sözlükteki öğrenilmiş renk kavramları; DELTA dev'de seçildi):"]
    secim = None
    for ad, (kfn, par) in adaylar.items():
        _, _, fd, *_ = olc_kural(kume["dev"], renk_sira, kfn)
        pt, rt, ft, *_ = olc_kural(kume["test"], renk_sira, kfn)
        ek_bilgi = "" if par is None else f"(DELTA={par[1]})"
        satirlar.append(f"  {ad:18s} {ek_bilgi:14s} dev F0.5 {fd:.3f} | "
                        f"TEST kesinlik {pt:.3f} duyarlılık {rt:.3f} F0.5 {ft:.3f}")
        if secim is None or fd > secim[1]:
            secim = (ad, fd, par)
    kural = {"olcut": "yok", "fark": 0.0} if secim[2] is None else {"olcut": secim[2][0], "fark": float(secim[2][1])}
    satirlar.append(f"Seçilen telefon kuralı: {secim[0]} -> {kural}")
    (KOK / "models" / "renk_kurali.json").write_text(json.dumps(kural), encoding="utf-8")

    metin = "\n".join(satirlar)
    print(metin)
    (KOK / "sonuclar" / "renk_baglama.txt").write_text(metin + "\n", encoding="utf-8")

if __name__ == "__main__":
    main()
