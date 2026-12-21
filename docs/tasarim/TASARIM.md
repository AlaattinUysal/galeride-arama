# FotoBul – tasarım belirtimi

Material 3, Jetpack Compose. Hedef ekran: Pixel 7 (412 × 915 dp). Tüm metinler Türkçe.
Görseller `ekranlar/` klasöründe (1080 px genişlik, dp × 2.62). Her ekranın tam CSS'i (ölçüler, renkler, boşluklar) `html/` klasöründeki aynı adlı dosyada; bir değerden emin değilsen oradan oku.

## 1. Kimlik

| Konu | Karar | Dosya |
|---|---|---|
| Renk | Sabit palet, **dinamik renk yok**. Ana renk koyu turkuaz `#005F73`, vurgu mercan (tertiary) `#A0411C` / koyu `#FFB59D`, yüzeyler hafif soğuk nötr. Tüm roller açık + koyu. | `compose/Color.kt`, `compose/Theme.kt`, `design-tokens.json`, `belirtecler/renk-rolleri.png` |
| Yazı | Başlık rolleri (display → titleLarge) **Figtree SemiBold**, diğerleri sistem **Roboto**. Figtree TTF'leri uygulamaya gömülü (çevrimdışı). | `compose/Type.kt`, `compose/font/*.ttf`, `belirtecler/tipografi-sekil-bosluk.png` |
| Şekil | extraSmall 4, small 8, medium 12, large 16, extraLarge 28 dp | `compose/Shape.kt` |
| Boşluk | 16 dp kenar; bileşen arası 8 / 12 / 16 dp; dokunma alanı ≥ 48 dp | – |
| Izgara | 4 sütun, 4 dp aralık, 1:1 kırpma (`ContentScale.Crop`), 4 dp köşe | – |
| Simge | Material Symbols Rounded → Compose'da `Icons.Rounded.*` / `Icons.AutoMirrored.Rounded.*` (material-icons-extended zaten bağımlılıklarda) | – |
| Uygulama simgesi | Adaptive icon: arka plan `#005F73`, ön plan beyaz çerçeve + mercan `#FF8A65` büyüteç, monochrome katmanı | `simge/`, `belirtecler/uygulama-simgesi.png` |

### Çip türleri (tanınan kelimeler)

| Tür | Kap / içerik rengi | Öncü simge | Metin |
|---|---|---|---|
| Kavram | secondaryContainer / onSecondaryContainer | `Label` | `yaşlı`; eşlemede `kız → kız çocuğu` (ok `ArrowForward` 16 dp, hedef kalın) |
| Tarih | tertiaryContainer / onTertiaryContainer | `Event` | `geçen yaz` |
| Kişisel kavram | primaryContainer / onPrimaryContainer | `Bookmark` | `Boncuk` |
| Tanınmadı | errorContainer / onErrorContainer | `Error` | `xyz: tanınmadı` |
| Otomatik tamamlama | şeffaf, kenar outlineVariant, onSurfaceVariant | `NorthWest` | önek normal, tamamlanan kısım kalın (`kız`**`çocuğu`**) |
| Örnek sorgu (ana ekran) | şeffaf, kenar outlineVariant, onSurface; simge primary | `Search` | `karda köpek` |

Çip: yükseklik 32 dp, köşe 8 dp, simge 18 dp, labelLarge. Türler yalnızca renkle değil simgeyle de ayrılır.
Tanınan kelime çipleri tıklanmaz: `AssistChip(onClick = {})` yerine renkleri özelleştirilmiş, tıklanamayan bir `Surface` + `Row` da olur; Material görünümünde kalsın.

### Rozetler
- Kısmi eşleşme `2/3`: sağ alt köşe, 4 dp içeride; kap inverseSurface %88, metin inverseOnSurface, labelSmall, yükseklik 20 dp, tam yuvarlak. Payda = sorgudaki terim sayısı, pay = `matchedTerms`.
- Önizleme önerisi `+`: sağ üst, 28 dp daire, surfaceContainerLowest %92, `Add` simgesi primary. Dokunulunca: 3 dp primary çerçeve + sol altta primary dolgulu `✓ eklendi` rozeti.

## 2. Ekranlar

Ekran ↔ kod: 1 → `ui/common/PhotoGrid.kt` (`PermissionRequest`); 2–5 → `ui/search/SearchScreen.kt`; 6 → `ui/detail/PhotoDetailScreen.kt`; 7–9 → `ui/personal/PersonalConceptScreens.kt`.

### 1 · İzin (`01-izin.png`, `01-izin-koyu.png`)
- Üstte 40 dp primary kare logo (12 dp köşe, `ImageSearch` simgesi onPrimary) + “FotoBul” (Figtree Bold 22).
- Kolaj: 3 × 2, 92 dp kareler, 16 dp köşe, hafif döndürülmüş (−6…+5°), %60 opaklık; ortada 88 dp primaryContainer daire + 44 dp `ImageSearch`, etrafında 8 dp surface halkası. Kolaj galerideki ilk birkaç fotoğraf değil (izin yok) — `res/drawable` altındaki 6 örnek görsel ya da düz surfaceContainerHigh kareler kullan; görsel yoksa düz kareler yeterli.
- Başlık “Fotoğraflarını yazarak bul” (headlineMedium). Gövde: “Fotoğraflarını Türkçe arayabilmen için galerine erişmem gerekiyor. Fotoğrafların cihazından hiçbir zaman çıkmaz.” (bodyLarge, onSurfaceVariant).
- İki satır (40 dp yuvarlak surfaceContainerHigh içinde 20 dp primary simge): `CloudOff` “İnternet gerekmez / Fotoğraflar telefonunda bir kez indekslenir.”; `Bolt` “Arama anında / Ararken model çalışmaz, sonuç milisaniyeler içinde gelir.”
- Altta tam genişlik `Button` (yükseklik 56 dp, `PhotoLibrary` simgesi) “Galeriye erişim ver”; altında bodySmall ortalı “İzni istediğin zaman telefonunun Ayarlar bölümünden geri alabilirsin.”

### 2 · Ana ekran, arama boş (`02-ana-ekran.png`)
- Üst satır: 40 dp logo + “FotoBul” (titleLarge, Figtree Bold) ve altında “Galerinde Türkçe ara · cihaz içinde” (bodyMedium, onSurfaceVariant); sağda `MoreVert` IconButton.
- Arama kutusu: 56 dp, 28 dp köşe, surfaceContainerHigh, öncü `Search`, ipucu “Ara: sahilde gün batımı, geçen yaz kar…”. M3 `SearchBar`/`DockedSearchBar` ya da `TextField` + aynı görünüm.
- Örnek sorgu çipleri `FlowRow` (8 dp aralık): “karda köpek”, “sahilde gün batımı”, “bisikletli çocuk”, “geçen yaz”. Dokununca sorguyu doldurur.
- Durum satırı: `CheckCircle` (20 dp primary) + “300 fotoğraf aranabilir” (labelLarge) · `Refresh` IconButton (yeniden tara) · `FilledTonalButton` (`Bookmark`) “Kavramlarım”.
- “Tüm fotoğraflar” (labelLarge, onSurfaceVariant) ve 4 sütunlu galeri.

### 3 · İndeksleme sürüyor (`03-indeksleme.png`)
- Durum satırı “120 fotoğraf aranabilir” (indekslenen sayı); `Refresh` pasif (onSurface %38).
- Altında surfaceContainerLow kart (12 dp köşe): `Sync` simgesi + “İndeksleniyor: 120 / 300 · 104 ms/fotoğraf” (“· 104 ms/fotoğraf” onSurfaceVariant, normal kalınlık) ve determinate `LinearProgressIndicator`.
- Izgarada henüz indekslenmemiş fotoğraflar: surface %60 örtü + sağ altta 16 dp `HourglassEmpty`. İndekslenenler normal ve hemen aranabilir.

### 4 · Arama sonuçları (`04-arama-sonuclari.png`, koyu, `04b-cip-turleri.png`)
- Arama kutusu genişlemiş: öncü `ArrowBack` (aramayı temizleyip geri döner), sondaki `Close` (metni siler).
- “Tanınan kelimeler” (labelMedium, onSurfaceVariant) + tür çipleri (yukarıdaki tablo). 4b: tanınmayan kelime varsa altta küçük not: `Info` 16 dp + ““xyz” sözlükte yok; arama onu atlayarak yapıldı.”
- Otomatik tamamlama: yatay `LazyRow` SuggestionChip'ler (yalnızca öneri varken).
- `HorizontalDivider`.
- Başlık satırı: “Tam eşleşenler” (titleMedium SemiBold) + “ · 3 sonuç” (onSurfaceVariant); sağda `Bolt` (14 dp, tertiary) + “49 ms (model çalışmadan)” (labelMedium). ms = `SearchOutcome.elapsedMs`.
- Tam eşleşen ızgarası.
- Ayrı, belirgin ikinci bölüm: surfaceContainerLow, 1 dp outlineVariant kenar, 16 dp köşe, 12 dp iç boşluk. “Kısmen eşleşenler (12)” (titleMedium) + “Sorgudaki kavramların yalnızca bir kısmını içeriyor.” (bodyMedium, onSurfaceVariant) + rozetli ızgara.
- Uygulama: tek `LazyVerticalGrid`; başlıklar ve bölüm kutusu `GridItemSpan(maxLineSpan)` ile. Bölüm kutusunun arka planı ızgara öğelerini de kapsamalı (ör. bölümü tek bir span öğesi içinde iç ızgara/`FlowRow` olarak çiz ya da her hücreye arka plan ver).

### 5 · Sonuç yok (`05-sonuc-yok-birlikte.png`, `05b-sonuc-yok-sozluk.png`)
- Ortak: arama kutusu + tanınan kelimeler; ortada boş durum çizimi (112 dp surfaceContainerHigh daire, 6 dp surface halka, 48 dp `SearchOff`; arkasında iki eğik yuvarlak kare: surfaceContainerHighest −10°, secondaryContainer +9°). Başlık titleLarge ortalı, açıklama bodyMedium.
- 5a (terim var, tam eşleşme yok): “Tüm kelimeleri birlikte içeren fotoğraf bulunamadı.” / “Bir kelimeyi çıkarmayı dene ya da kısmen eşleşenlere göz at.” · `FilledTonalButton` “Kısmen eşleşenleri göster (N)” (kısmi sonuç yoksa gizle; dokununca kısmi bölümü gösterir) · “Daha az kelimeyle ara” + terimlerden birini çıkararak üretilen AssistChip'ler.
- 5b (hiç terim yok, yalnızca tanınmayanlar): tüm kelimeler hata çipi; “Sorgudaki kelimelerin hiçbiri sözlükte yok.” / “FotoBul N Türkçe kavram tanıyor: nesne, yer, renk ve olay adlarıyla dene.” (N sözlükten) · “Bunları dene” örnek çipleri · `TextButton` (`Bookmark`) “Kendi kavramını tanımla” → kavramlar ekranı.

### 6 · Fotoğraf ayrıntısı (`06-fotograf-ayrintisi.png`, `06-...-koyu-teknik-acik.png`)
- `TopAppBar`: geri + başlık olarak çekim tarihi (“14 Ocak 2026”, `tr` yerel ayarı) + `MoreVert`. Kaydırınca kap surfaceContainer (`TopAppBarDefaults.pinnedScrollBehavior`).
- Fotoğraf tam genişlik, 4:3, 16 dp köşe.
- “Bu fotoğrafta” (titleLarge Figtree) + “Yanlış bir etiketi “değil” ile çıkar; fotoğraf o kavramın aramasından çıkar.”
- Etiket listesi (`ListItem` ya da satır, min 56 dp, aralarında outlineVariant ayraç): üstte etiket (bodyLarge), altta kategori (bodySmall). Sağda `TextButton` `Close` 18 dp + “değil”.
  - Kişisel kavram: etiket primaryContainer küçük çip (28 dp, `Bookmark`), altında “kişisel kavram”.
  - Çıkarılmış: üstü çizili (onSurfaceVariant), alt satır error renginde “çıkarıldı · bu kavramın aramasında görünmeyecek”, sağda `TextButton` (`Undo`) “Geri al” — veri katmanında geri alma yoksa düğmeyi koyma, yalnızca durum metnini göster.
- “Teknik ayrıntılar”: surfaceContainerLow kart, 56 dp başlık satırı (`Tune` + metin + `KeyboardArrowDown/Up`), **varsayılan kapalı**, `animateContentSize`. Açıkken tablo: Etiket | Kategori | z skoru | Rakip farkı (sağa yaslı, tabular rakamlar), altında not “Kişisel kavramlar z skoru yerine örneklere benzerlikle eşleşir (0.81).” (değer gerçek veriden).

### 7 · Kişisel kavramlarım (`07-kisisel-kavramlarim.png`, `07b-kavramlarim-bos.png`)
- `TopAppBar` “Kişisel kavramlarım”.
- Açıklama kartı: secondaryContainer, 12 dp köşe, `Info` + “Galerinden birkaç örnek fotoğraf seçerek kendi kavramını tanımla (ör. “Boncuk”, “annemin evi”). Sonra Türkçe arayabilirsin: “Boncuk'la sahilde”.”
- Her kavram `OutlinedCard` (surfaceContainerLow): ad (Figtree SemiBold 18) + grup etiketi (24 dp, outlineVariant kenarlı küçük kutu, labelMedium), meta “4 örnek · 1 “bu değil”” (bodyMedium), sağda `Delete` IconButton; altta örneklerden 3 küçük resim (72 dp, 8 dp köşe, 6 dp aralık).
- `ExtendedFloatingActionButton` “Yeni kavram” (`Add`, primaryContainer).
- Boş durum (7b): açıklama kartı kalır; ortada çizim (`BookmarkAdd`), “Henüz kavramın yok” / “Evcil hayvanın, bir yer ya da bir eşya… En az 3 örnek fotoğraf seçmen yeterli.”

### 8 · Yeni kavram – örnek seçimi (`08-yeni-kavram-secim.png`, `08b-...-pasif.png`)
- `TopAppBar` (`Close`) “Yeni kavram”.
- `OutlinedTextField` ×2: “Kavram adı (ör. Boncuk)”, “Grup (isteğe bağlı, ör. kedilerim)”.
- “Örnek fotoğrafları seç” (titleMedium) + “Kavramı en iyi gösteren fotoğraflara dokun.”
- Izgara, seçilebilir hücre (`Modifier.toggleable`, rol Checkbox): seçilmemiş → sağ üstte 20 dp beyaz kenarlı boş daire; seçili → hücre primaryContainer zemin, görsel 0.88 ölçek + 12 dp köşe, 3 dp primary çerçeve, sağ üstte 24 dp primary daire içinde `Check`. Geçiş `animateFloatAsState`.
- Altta sabit `BottomAppBar` (80 dp, surfaceContainer): “3 fotoğraf seçildi” (titleMedium) + altında “en az 3”; 3'ten azsa error renginde “en az 3 gerekli · 1 tane daha seç” ve `Button` “Önizle” (`Visibility`) `enabled = false`.

### 9 · Yeni kavram – önizleme (`09-yeni-kavram-onizleme.png`)
- `TopAppBar` “Önizleme: Karabas”.
- ““Karabas” ile **4 fotoğraf** eşleşecek (seçtiğin 4 örnek dahil).” (bodyLarge).
- Eşit genişlikte iki düğme (48 dp): `OutlinedButton` “Örnekleri değiştir”, `Button` (`Check`) “Kaydet”.
- “Eşleşenler” (labelLarge, onSurfaceVariant) + ızgara.
- Ayrı bölüm (5. ekrandaki kutu stili): “Bunlar da “Karabas” mı?” + “Benzer ama emin olunamayan fotoğraflar. Doğru olanlara dokun: örnek olarak eklenir ve kavram güçlenir. Dokunmadıkların kavrama girmez.” + `+` rozetli öneri ızgarası.

## 3. Hareket ve erişilebilirlik
- Yalnızca standart geçişler: `AnimatedVisibility` (fade), `animateContentSize`, seçim ölçeği.
- Metin kontrastı ≥ 4.5:1 (palette doğrulandı). Simge düğmelerine `contentDescription`. Dokunma alanı ≥ 48 dp (çipler görselde 32 dp, `minimumInteractiveComponentSize` ile 48).
- Fotoğraf hücrelerinde `contentDescription` null ya da kısa açıklama; seçim hücrelerinde durum (`Role.Checkbox`, seçili/değil).
