Bu repodaki Android uygulamasının (FotoBul; Kotlin + Jetpack Compose, Material 3) arayüzünü `docs/tasarim/` klasöründeki tasarıma birebir uyacak şekilde yeniden düzenle.

## Önce oku
1. `docs/tasarim/TASARIM.md`: ekran ekran belirtim, renk/çip/rozet kuralları, ekran ↔ dosya eşlemesi.
2. `docs/tasarim/ekranlar/*.png`: hedef görüntüler (Pixel 7, 412 × 915 dp). Uygulamanın her ekranını bunlarla yan yana karşılaştır.
3. `docs/tasarim/html/*.html`: aynı ekranların kaynağı. Bir ölçü, boşluk, renk ya da metin konusunda tereddüt edersen değeri buradan al (1 CSS px = 1 dp).
4. `docs/tasarim/design-tokens.json`: renk rolleri (açık/koyu), tipografi, şekiller, boşluklar, çip türleri.

## Yapılacaklar
1. **Tema**: `docs/tasarim/compose/` altındaki `Color.kt`, `Type.kt`, `Shape.kt`, `Theme.kt` dosyalarını `android/app/src/main/java/tr/ktu/fotobul/ui/theme/` altına taşı (mevcut `Theme.kt`'nin yerine geçer). Dinamik renk tamamen kalkacak. `compose/font/*.ttf` dosyalarını `android/app/src/main/res/font/` altına kopyala (`figtree_medium.ttf`, `figtree_semibold.ttf`, `figtree_bold.ttf`). Lisans dosyası `OFL-Figtree.txt`'yi `docs/` altında bırak.
2. **Uygulama simgesi**: `docs/tasarim/simge/` → `ic_launcher_foreground.xml` ve `ic_launcher_monochrome.xml` dosyalarını `res/drawable/` altına (mevcut ön planın yerine), `ic_launcher.xml` dosyasını `res/mipmap-anydpi-v26/` altına koy. `res/values/colors.xml` içindeki `ic_launcher_background` değerini `#005F73` yap.
3. **Ekranlar**: `TASARIM.md` bölüm 2'deki 9 ekranı ve durum varyantlarını (3 indeksleme, 4b çip türleri, 5a/5b sonuç yok, 7b boş liste, 8b pasif Önizle) uygula:
   - 1 → `ui/common/PhotoGrid.kt` (`PermissionRequest`)
   - 2, 3, 4, 5 → `ui/search/SearchScreen.kt`
   - 6 → `ui/detail/PhotoDetailScreen.kt`
   - 7, 8, 9 → `ui/personal/PersonalConceptScreens.kt`
   Tekrar eden parçaları ortak composable'lara ayır (ör. `ui/common/` altına `QueryChips.kt`: tanınan kelime çipleri; `PhotoCell`: rozet/seçim katmanlı hücre; `EmptyState`; `SectionBox`).
4. **Yalnızca Material 3 bileşenleri** ve `Icons.Rounded.*` / `Icons.AutoMirrored.Rounded.*` (material-icons-extended zaten ekli). Özel çizim yok; sabit renk/punto yazma, her zaman `MaterialTheme.colorScheme` / `typography` / `shapes` kullan.

## Veriyle ilgili notlar
- Tanınan kelimeler `SearchOutcome.query` (`ParsedQuery`) içinden gelir: `terms` (kavram; `label` “kız → kız çocuğu” biçimindeyse ok ve kalın hedefle göster), `dateLabels` (tarih çipi), `unknown` (“<kelime>: tanınmadı”). Kişisel kavram çipini ayırt etmek için mevcut veride bir işaret yoksa `QueryTerm`'e yalnızca görüntüleme amaçlı bir alan ekle; arama mantığını değiştirme.
- Kısmi rozet `matchedTerms / toplam terim`. Süre `elapsedMs`. İndeksleme satırı `IndexProgress`'ten.
- “Geri al” (ayrıntı ekranı) yalnızca veri katmanında geri alma varsa; yoksa satır yalnızca “çıkarıldı” durumunu gösterir.
- 5b'deki kavram sayısı sözlükten okunsun, sabit yazılmasın.
- Tasarımdaki örnek metinler (Karabas, Boncuk, 300 fotoğraf, 49 ms, tarih) yalnızca örnek; hepsi gerçek veriden gelecek.

## Dokunma
- Arama, indeksleme, ML, sözlük ve veritabanı mantığı (`search/`, `indexing/`, `ml/`, `data/`, `personal/`): yalnızca UI için gereken küçük ekler.
- Paket adı `tr.ktu.fotobul`, `applicationId`, `namespace` ve `fotobul_indeks.db` dosya adı **aynı kalacak** (değişirse cihazdaki indeks kaybolur). Görünen ad, tema, `Application` sınıfı zaten FotoBul olarak değiştirildi.
- Çalışma ağacında commit edilmemiş değişiklikler var: onları geri alma, ezme ya da commit etme. Commit'i ben yapacağım.

## Bitirince
- `cd android && ./gradlew assembleDebug testDebugUnitTest` hatasız geçsin.
- Pixel 7 emülatöründe açık ve koyu temada her ekranın ekran görüntüsünü al, `docs/tasarim/ekranlar/` altındaki görsellerle karşılaştır; fark kalan yerleri düzelt.
- Sonunda değiştirdiğin dosyaların listesini ve tasarımdan bilerek saptığın yerleri (nedeniyle) yaz.
