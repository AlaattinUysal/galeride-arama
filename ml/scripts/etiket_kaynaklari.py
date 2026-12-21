"""Değerlendirme etiketleri: kavramlarımızı etiketli veri kümelerine eşler (Rapor 1.1.3).

İlke: her kavram yalnızca onu EKSİKSİZ etiketleyen kaynakta ölçülür; yoksa yanlış pozitif/negatif sayımı bozulur.
  - COCO 2017 val (güçlü): 80 nesne sınıfı her fotoğrafta işaretli -> "bu fotoğrafta köpek yok" güvenilir.
    Nesne fotoğrafın en az %5'ini kaplıyorsa olumlu; yalnızca daha küçük örnekleri varsa ölçüm dışı
    (köşedeki minik bir fincan için fotoğrafın "fincan fotoğrafı" sayılması beklenmez; model de bütün
    görüntüye bakar).
  - Places365 val (güçlü): her fotoğrafın tek bir sahne türü var. Mekân kavramı için olumlu türler ve
    karışabilecek yakın türler (ölçüm dışı) tanımlanır; geri kalan türler olumsuzdur.
  - Flickr8k ve COCO açıklamaları (zayıf): açıklamada anahtar kelime geçiyorsa olumlu. Açıklamalar her şeyi
    anmadığı için kesinlik olduğundan düşük ölçülür. Yalnızca güçlü kaynağı olmayan kavramlarda kullanılır.

Her etiket matrisi: Y (olumlu) ve M (ölçüme dahil mi) [fotoğraf, kavram] boolean.
"""
import json
import re
from collections import defaultdict
from pathlib import Path

import numpy as np

# COCO sınıfı -> kavram kökleri
COCO = {
    "person": ["kişi"], "bicycle": ["bisiklet"], "car": ["araba"], "motorcycle": ["motosiklet"],
    "airplane": ["uçak"], "bus": ["otobüs"], "train": ["tren"], "truck": ["kamyon"], "boat": ["tekne"],
    "traffic light": ["trafik lambası"], "bird": ["kuş"], "cat": ["kedi"], "dog": ["köpek"], "horse": ["at"],
    "sheep": ["koyun"], "cow": ["inek"], "elephant": ["fil"], "bear": ["ayı"], "zebra": ["zebra"],
    "giraffe": ["zürafa"], "backpack": ["sırt çantası"], "umbrella": ["şemsiye"], "handbag": ["çanta"],
    "suitcase": ["valiz"], "skis": ["kayak"], "sports ball": ["top"], "skateboard": ["kaykay"],
    "surfboard": ["sörf"], "tennis racket": ["tenis"], "bottle": ["şişe"], "wine glass": ["bardak"],
    "cup": ["fincan"], "fork": ["çatal bıçak"], "knife": ["çatal bıçak"], "banana": ["muz"],
    "apple": ["elma"], "sandwich": ["tost"], "orange": ["portakal"], "carrot": ["havuç"], "pizza": ["pizza"],
    "donut": ["donut"], "cake": ["pasta"], "chair": ["sandalye"], "couch": ["koltuk"],
    "potted plant": ["saksı bitkisi"], "bed": ["yatak"], "dining table": ["masa"], "toilet": ["klozet"],
    "tv": ["televizyon"], "laptop": ["bilgisayar"], "cell phone": ["telefon"], "oven": ["fırın"],
    "sink": ["lavabo"], "refrigerator": ["buzdolabı"], "book": ["kitap"], "clock": ["saat"],
    "vase": ["vazo"], "teddy bear": ["oyuncak ayı"], "bench": ["bank"],
}
# COCO'da bir kavramın alt türü ayrı işaretlenmediği için o kavramın ölçümünden çıkarılacak sınıflar yok;
# ancak bazı kavramlar COCO sınıfının üst kümesidir (çanta: sırt çantası/valiz de çantadır) -> ölçüm dışı.
COCO_DISI = {"çanta": ["backpack", "suitcase"], "kayak": ["snowboard"], "tekne": [], "fincan": ["wine glass"],
             "bardak": ["cup"]}

# kavram -> (olumlu Places türleri, ölçüm dışı yakın türler)
PLACES = {
    "sahil": ("beach", "coast beach_house ocean lagoon wave swimming_hole boardwalk pier harbor islet"),
    "deniz": ("ocean coast wave", "beach lagoon harbor pier islet boat_deck berth underwater/ocean_deep oilrig lighthouse beach_house iceberg ice_floe"),
    "dağ": ("mountain mountain_snowy", "mountain_path valley cliff butte canyon volcano glacier ski_slope ski_resort badlands crevasse rock_arch tundra snowfield"),
    "orman": ("forest/broadleaf forest_path forest_road bamboo_forest rainforest", "tree_farm park swamp botanical_garden hunting_lodge/outdoor campsite picnic_area tree_house"),
    "göl": ("lake/natural pond", "fishpond lagoon swimming_hole marsh dam river hot_spring watering_hole boathouse"),
    "nehir": ("river creek canal/natural", "canal/urban waterfall swimming_hole lake/natural bridge rope_bridge viaduct dam swamp marsh"),
    "şelale": ("waterfall", "river creek swimming_hole hot_spring grotto"),
    "kar": ("snowfield mountain_snowy ski_slope igloo", "glacier ice_shelf iceberg ice_floe ski_resort tundra crevasse ice_skating_rink/outdoor"),
    "şehir": ("downtown skyscraper", "street plaza office_building building_facade alley crosswalk residential_neighborhood apartment_building/outdoor highway bridge tower slum medina promenade parking_lot industrial_area viaduct"),
    "sokak": ("street alley crosswalk", "downtown residential_neighborhood plaza medina promenade driveway slum shopfront bazaar/outdoor market/outdoor highway fire_escape courtyard"),
    "köprü": ("bridge rope_bridge viaduct", "aqueduct canal/urban river creek"),
    "cami": ("mosque/outdoor", "kasbah medina palace mausoleum temple/asia synagogue/outdoor church/outdoor tower"),
    "kilise": ("church/indoor church/outdoor", "synagogue/outdoor mosque/outdoor temple/asia mausoleum castle catacomb"),
    "kale": ("castle", "palace kasbah mansion ruin tower moat/water throne_room church/outdoor"),
    "müze": ("museum/indoor museum/outdoor natural_history_museum science_museum art_gallery", "archive atrium/public lobby"),
    "park": ("park", "playground picnic_area botanical_garden formal_garden lawn japanese_garden zen_garden topiary_garden yard courtyard forest_path plaza promenade amusement_park water_park golf_course pond roof_garden gazebo/exterior campus"),
    "kafe": ("coffee_shop", "cafeteria restaurant restaurant_patio diner/outdoor bar pub/indoor bakery/shop ice_cream_parlor food_court beer_garden sushi_bar pizzeria fastfood_restaurant delicatessen dining_room dining_hall banquet_hall wet_bar beer_hall booth/indoor"),
    "restoran": ("restaurant restaurant_patio fastfood_restaurant pizzeria sushi_bar diner/outdoor", "coffee_shop cafeteria food_court bar pub/indoor beer_hall beer_garden banquet_hall dining_room dining_hall restaurant_kitchen booth/indoor ice_cream_parlor bakery/shop delicatessen wet_bar"),
    "stadyum": ("stadium/baseball stadium/football stadium/soccer", "football_field soccer_field baseball_field athletic_field/outdoor arena/hockey arena/rodeo arena/performance bullring racecourse raceway amphitheater volleyball_court/outdoor basketball_court/indoor"),
    "havalimanı": ("airport_terminal airfield runway", "airplane_cabin hangar/indoor hangar/outdoor heliport landing_deck cockpit waiting_room ticket_booth bus_station/indoor train_station/platform subway_station/platform escalator/indoor lobby"),
    "pazar": ("bazaar/indoor bazaar/outdoor market/outdoor flea_market/indoor", "market/indoor supermarket general_store/indoor general_store/outdoor medina shopfront food_court delicatessen butchers_shop candy_store gift_shop"),
    "ev": ("house cottage chalet beach_house cabin/outdoor manufactured_home", "residential_neighborhood village inn/outdoor hotel/outdoor motel porch patio yard driveway barn shed apartment_building/outdoor farm oast_house hunting_lodge/outdoor tree_house igloo castle palace mansion"),
    "mutfak": ("kitchen", "restaurant_kitchen galley pantry dining_room wet_bar utility_room"),
    "salon": ("living_room television_room", "home_theater recreation_room playroom dining_room waiting_room lobby reception bedchamber childs_room dorm_room hotel_room attic alcove"),
    "yatak odası": ("bedroom bedchamber", "hotel_room dorm_room childs_room nursery hospital_room youth_hostel berth alcove attic living_room"),
    "banyo": ("bathroom", "shower jacuzzi/indoor locker_room sauna utility_room laundromat"),
    "havuz": ("swimming_pool/indoor swimming_pool/outdoor", "water_park jacuzzi/indoor swimming_hole hot_spring fountain fishpond pond lagoon"),
    "bahçe": ("formal_garden vegetable_garden botanical_garden japanese_garden topiary_garden roof_garden", "zen_garden yard park lawn greenhouse/indoor greenhouse/outdoor orchard patio courtyard picnic_area tree_farm vineyard gazebo/exterior porch"),
    "oyun parkı": ("playground", "park ball_pit playroom sandbox amusement_park water_park kindergarden_classroom recreation_room schoolhouse"),
    "alışveriş merkezi": ("shopping_mall/indoor", "department_store food_court escalator/indoor atrium/public clothing_store shoe_shop jewelry_shop toyshop gift_shop bookstore supermarket lobby market/indoor general_store/indoor drugstore pharmacy candy_store fabric_store hardware_store shopfront"),
    "market": ("supermarket", "department_store shopping_mall/indoor delicatessen drugstore pharmacy candy_store general_store/indoor general_store/outdoor market/indoor bazaar/indoor flea_market/indoor hardware_store pet_shop butchers_shop bakery/shop gift_shop toyshop shopfront"),
    "istasyon": ("train_station/platform subway_station/platform", "bus_station/indoor railroad_track train_interior airport_terminal escalator/indoor waiting_room ticket_booth"),
    "liman": ("harbor", "pier boat_deck berth boathouse coast canal/urban lighthouse dam ocean loading_dock oilrig"),
    "sınıf": ("classroom kindergarden_classroom lecture_room", "art_school schoolhouse conference_room auditorium library/indoor computer_room biology_laboratory chemistry_lab physics_laboratory"),
    "ofis": ("office office_cubicles home_office", "conference_room computer_room reception waiting_room server_room television_studio archive office_building lobby"),
    "kütüphane": ("library/indoor", "bookstore archive home_office library/outdoor"),
    "spor salonu": ("gymnasium/indoor", "martial_arts_gym basketball_court/indoor locker_room boxing_ring arena/hockey volleyball_court/outdoor ice_skating_rink/indoor"),
    "meydan": ("plaza", "downtown street courtyard promenade fountain medina crosswalk campus"),
    "lunapark": ("amusement_park carrousel", "water_park amusement_arcade playground ball_pit"),
    "akvaryum": ("aquarium", "underwater/ocean_deep pet_shop fishpond"),
    "otopark": ("parking_lot parking_garage/indoor parking_garage/outdoor", "driveway garage/indoor garage/outdoor gas_station street loading_dock auto_showroom junkyard"),
    "benzin istasyonu": ("gas_station", "parking_lot garage/indoor garage/outdoor repair_shop highway loading_dock"),
    "iskele": ("pier", "boardwalk harbor boathouse berth beach promenade lake/natural coast raft"),
    "deniz feneri": ("lighthouse", "coast tower harbor water_tower windmill"),
    "köy": ("village", "residential_neighborhood farm medina slum kasbah house cottage chalet field_road"),
    "yol": ("highway desert_road forest_road field_road", "street crosswalk driveway mountain_path forest_path runway raceway viaduct bridge alley railroad_track"),
    "inşaat": ("construction_site", "excavation archaelogical_excavation industrial_area junkyard landfill trench loading_dock"),
    "antik kent": ("ruin archaelogical_excavation", "amphitheater castle kasbah mausoleum temple/asia aqueduct arch burial_chamber catacomb excavation"),
    "çöl": ("desert/sand desert/vegetation", "badlands butte canyon desert_road beach sandbox"),
    "mağara": ("grotto", "catacomb burial_chamber rock_arch crevasse cliff canyon"),
    "tarla": ("field/cultivated corn_field wheat_field hayfield", "rice_paddy field/wild pasture farm vegetable_garden orchard vineyard field_road lawn tree_farm corral wind_farm"),
    "çim": ("lawn", "park yard golf_course field/wild pasture football_field soccer_field athletic_field/outdoor picnic_area formal_garden botanical_garden playground campus baseball_field hayfield"),
    "ada": ("islet", "coast ocean lagoon beach lake/natural"),
    "dalga": ("wave", "ocean coast beach"),
    "kamp": ("campsite", "picnic_area forest_path field/wild tree_house cabin/outdoor"),
    "piknik": ("picnic_area", "park campsite lawn yard patio beer_garden"),
}

# Zayıf etiket: açıklamada geçen anahtar kelimeler (Flickr8k ve COCO açıklamaları)
ANAHTAR = {
    "köpek": "dog dogs puppy puppies", "kedi": "cat cats kitten", "kuş": "bird birds", "at": "horse horses",
    "inek": "cow cows cattle", "koyun": "sheep", "bebek": "baby babies infant",
    "çocuk": "child children kid kids toddler|little boy|little girl|young boy|young girl",
    "kalabalık": "crowd", "gelin": "bride", "damat": "groom", "çift": "couple", "aile": "family",
    "polis": "police", "asker": "soldier soldiers military", "dövme": "tattoo tattoos tattooed",
    "deniz": "ocean sea", "sahil": "beach shore", "dağ": "mountain mountains", "orman": "forest woods",
    "göl": "lake", "nehir": "river stream creek", "şelale": "waterfall", "kar": "snow snowy",
    "çiçek": "flower flowers", "ağaç": "tree trees", "gece": "night", "gün batımı": "sunset",
    "şehir": "city", "sokak": "street sidewalk", "köprü": "bridge", "bina": "building buildings", "park": "park",
    "araba": "car cars", "otobüs": "bus", "tren": "train", "tekne": "boat boats canoe kayak",
    "bisiklet": "bicycle bicycles bike bikes cyclist", "motosiklet": "motorcycle motorbike|dirt bike",
    "futbol maçı": "soccer football", "konser": "concert", "gözlük": "glasses sunglasses",
    "çanta": "bag backpack purse", "kum": "sand sandy", "çim": "grass grassy lawn",
    "kaya": "rock rocks rocky boulder boulders", "su": "water", "dalga": "wave waves", "havuz": "pool",
    "top": "ball", "kask": "helmet helmets", "şapka": "hat hats cap", "mont": "jacket coat",
    "güneş gözlüğü": "sunglasses", "basketbol": "basketball", "tenis": "tennis", "voleybol": "volleyball",
    "yüzme": "swimming swims swim swimmer", "koşu": "marathon runners jogging jogger joggers|foot race|running race",
    "kayak": "ski skiing skier skiers skis", "sörf": "surf surfer surfers surfing surfboard",
    "tırmanış": "climbing climber climbs|rock climbing", "dalış": "scuba diver divers",
    "kaykay": "skateboard skateboarder skateboarding skateboards",
    "oyun parkı": "playground swing swings|jungle gym", "sis": "fog foggy mist misty", "yağmur": "rain rainy",
    "şemsiye": "umbrella umbrellas", "balon": "balloon balloons", "bayrak": "flag flags", "gitar": "guitar",
    "davul": "drum drums", "kamp": "tent tents camping", "çöl": "desert", "tünel": "tunnel",
    "grafiti": "graffiti", "çeşme": "fountain", "deve": "camel camels", "ördek": "duck ducks",
    "kaz": "goose geese", "güvercin": "pigeon pigeons", "kartal": "eagle", "tavuk": "chicken chickens",
    "keçi": "goat goats", "kuğu": "swan swans", "maymun": "monkey monkeys", "mutfak": "kitchen",
    "banyo": "bathroom", "yatak odası": "bedroom", "salon": "|living room", "ofis": "office",
    "restoran": "restaurant", "kafe": "cafe|coffee shop", "havalimanı": "airport", "market": "grocery supermarket",
    "pizza": "pizza", "pasta": "cake cakes", "kitap": "book books", "telefon": "phone|cell phone",
    "bilgisayar": "laptop computer", "saat": "clock clocks wristwatch|a watch|his watch|her watch|wrist watch", "selfie": "selfie", "gülen insan": "smiling smiles smile",
    "uçak": "airplane plane jet", "kamyon": "truck trucks", "tavşan": "rabbit bunny", "fil": "elephant elephants",
    "zürafa": "giraffe giraffes", "zebra": "zebra zebras", "ayı": "bear bears", "sincap": "squirrel",
    "kelebek": "butterfly", "balık": "fish", "yumurta": "egg eggs", "ekmek": "bread", "dondurma": "|ice cream",
    # 2026-12-20 kapsam analizi: açıklamalarda sık geçip sözlükte karşılığı olmayanlar
    "kadın": "woman women lady ladies", "erkek": "man men guy guys gentleman",
    "yaşlı": "elderly grandmother grandfather grandma grandpa|old man|old men|old woman|old women|old lady|old ladies|"
             "older man|older men|older woman|older women|older lady|older ladies|old couple|older couple|"
             "older person|older people|elderly man|elderly woman|senior citizen|senior citizens",
    "kız çocuğu": "|little girl|little girls|young girl|young girls|small girl|small girls|toddler girl|baby girl",
    "erkek çocuğu": "|little boy|little boys|young boy|young boys|small boy|small boys|toddler boy|baby boy",
    "koşan": "running runs run sprinting sprints jogging jogs", "atlayan": "jumping jumps jump leaps leaping leap jumped midair",
    "oturan": "sitting sits sit seated", "yürüyen": "walking walks walk strolling strolls",
    "dans": "dancing dances dance dancer dancers", "bank": "bench benches",
    "kırmızı": "red", "beyaz": "white", "siyah": "black", "mavi": "blue", "yeşil": "green", "sarı": "yellow",
    "kahverengi": "brown", "turuncu": "orange", "pembe": "pink", "mor": "purple", "gri": "gray grey",
}


# Eş sesli / birleşik ifade temizliği: anahtar kelime bu ifadelerin içinde geçiyorsa kavram anlamına
# gelmez (Türkçede ayrı kelimedir). Eşleştirmeden önce açıklamadan silinir. Kaynak: tüm anahtarların
# açıklamalardaki önceki/sonraki kelime bağlamları tarandı (2026-12-20). Ayrıca "watch" (izlemek) saat'ten,
# "race" (yarış) koşu'dan anahtar olarak çıkarıldı.
HARIC = {
    "park": r"skate ?parks?|skating parks?|skateboard(ing)? parks?|amusement parks?|theme parks?|water ?parks?|"
            r"snow parks?|bike parks?|sprinkler parks?|baseball parks?|ball ?parks?|car parks?|trailer parks?|park rides?",
    "tenis": r"tennis balls?|tennis shoes?",
    "çift": r"couple of",
    "dağ": r"mountain bik(e|es|er|ers|ing)",
    "bisiklet": r"dirt bikes?|motocross bikes?",
    "araba": r"toy cars?|subway cars?|train cars?|roller coaster cars?",
    "kamyon": r"toy trucks?",
    "at": r"toy horses?|rocking horses?|horse statues?",
    "inek": r"cow statues?",
    "ayı": r"teddy bears?|stuffed bears?|bear statues?",
    "maymun": r"monkey bars?",
    "tavşan": r"bunny ears?",
    "tavuk": r"rubber chickens?",
    "ördek": r"rubber duck(s|ies|y)?",
    "balon": r"water balloons?",
    "bayrak": r"flag football",
    "uçak": r"jet ?ski(s|ing|er|ers)?|jets? of|jet[- ]black|toy (air)?planes?",
    "kayak": r"jet ?ski(s|ing|er|ers)?|water ?ski(s|ing|er|ers)?",
    "yüzme": r"swimming pools?|swim(ming)? trunks|swim(ming)? ?suits?|swim(ming)? shorts|swim(ming)? caps?|swim(ming)? goggles",
    "mont": r"life jackets?|life vests?",
    "dalga": r"waves (his|her|their)|waves? (to|at) (the )?(camera|crowd|someone|people|onlookers|spectators|photographer)|waving",
    "su": r"water bottles?|water balloons?|water guns?|water pistols?",
    "havuz": r"pool tables?|pool cues?|pool sticks?",
    "bebek": r"baby pools?|baby ducks?|baby birds?|baby goats?|baby kangaroos?",
    "aile": r"family rooms?",
    "ofis": r"office buildings?",
    "market": r"grocery bags?|grocery carts?",
    "erkek": r"snow ?m[ae]n",
    "koşan": r"running water|running shoes?|running shorts|run[- ]down|ski runs?|home runs?",
    "siyah": r"black and white (photo|picture|image|photograph)s?",
    "beyaz": r"black and white (photo|picture|image|photograph)s?",
}


def _anahtar_kelimeler(s):
    # "a b|c d|e f": ilk bloktaki kelimeler tek tek anahtardır; '|' sonrası her blok tek bir çok kelimeli ifadedir.
    out = []
    bloklar = s.split("|")
    out += bloklar[0].split()
    out += [b.strip() for b in bloklar[1:]]
    return out


def zayif(adlar, aciklamalar, kokler):
    """aciklamalar: ad -> [küçük harf açıklamalar]. Dönüş Y, M (M: kavramın anahtarı varsa tüm fotoğraflar)."""
    Y = np.zeros((len(adlar), len(kokler)), bool)
    M = np.zeros_like(Y)
    for j, k in enumerate(kokler):
        if k not in ANAHTAR:
            continue
        d = re.compile(r"\b(" + "|".join(map(re.escape, _anahtar_kelimeler(ANAHTAR[k]))) + r")\b")
        h = re.compile(r"\b(" + HARIC[k] + r")\b") if k in HARIC else None
        Y[:, j] = [any(d.search(h.sub(" ", c) if h else c) for c in aciklamalar.get(a, ())) for a in adlar]
        M[:, j] = True
    return Y, M


def flickr_aciklamalar(dosya):
    a = defaultdict(list)
    for s in Path(dosya).read_text(encoding="utf-8").splitlines():
        if "\t" in s:
            ad, m = s.split("\t", 1)
            a[ad.split("#")[0]].append(m.lower())
    return a


BELIRGIN_ALAN = 0.05


def coco_etiketleri(adlar, ek_dizini, kokler):
    ins = json.loads((Path(ek_dizini) / "instances_val2017.json").read_text())
    cap = json.loads((Path(ek_dizini) / "captions_val2017.json").read_text())
    ad_id = {im["file_name"]: im["id"] for im in ins["images"]}
    alan = {im["id"]: im["width"] * im["height"] for im in ins["images"]}
    sinif = {c["id"]: c["name"] for c in ins["categories"]}
    var = defaultdict(set)      # belirgin örneği olan sınıflar
    kucuk = defaultdict(set)    # yalnızca küçük örneği olan sınıflar (ölçüm dışı)
    for an in ins["annotations"]:
        ad = sinif[an["category_id"]]
        if an["area"] >= BELIRGIN_ALAN * alan[an["image_id"]]:
            var[an["image_id"]].add(ad)
        else:
            kucuk[an["image_id"]].add(ad)
    kj = {k: j for j, k in enumerate(kokler)}
    Y = np.zeros((len(adlar), len(kokler)), bool)
    M = np.zeros_like(Y)
    for i, a in enumerate(adlar):
        siniflar = var[ad_id[a]]
        kucukler = kucuk[ad_id[a]] - siniflar
        for c, ks in COCO.items():
            for k in ks:
                if k in kj:
                    M[i, kj[k]] = True
                    if c in siniflar:
                        Y[i, kj[k]] = True
        for c in kucukler:
            for k in COCO.get(c, []):
                if k in kj and not Y[i, kj[k]]:
                    M[i, kj[k]] = False
        for k, disi in COCO_DISI.items():
            if k in kj and not Y[i, kj[k]] and siniflar & set(disi):
                M[i, kj[k]] = False
    aciklama = defaultdict(list)
    idad = {v: k for k, v in ad_id.items()}
    for c in cap["annotations"]:
        aciklama[idad[c["image_id"]]].append(c["caption"].lower())
    return Y, M, aciklama


def places_etiketleri(adlar, dizin, kokler):
    tur = {}
    for s in (Path(dizin) / "categories_places365.txt").read_text().splitlines():
        ad, n = s.split()
        tur[int(n)] = ad[3:]  # "/b/bathroom" -> "bathroom"
    etiket = {}
    for s in (Path(dizin) / "places365_val.txt").read_text().splitlines():
        ad, n = s.split()
        etiket[ad] = tur[int(n)]
    turler = set(tur.values())
    Y = np.zeros((len(adlar), len(kokler)), bool)
    M = np.zeros_like(Y)
    t = np.array([etiket[a] for a in adlar])
    for j, k in enumerate(kokler):
        if k not in PLACES:
            continue
        pos, disi = (set(x.split()) for x in PLACES[k])
        bilinmeyen = (pos | disi) - turler
        assert not bilinmeyen, f"{k}: bilinmeyen Places türü {bilinmeyen}"
        Y[:, j] = np.isin(t, list(pos))
        M[:, j] = ~np.isin(t, list(disi))
    return Y, M
