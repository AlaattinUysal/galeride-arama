package tr.ktu.fotobul.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class SuffixMatcherTest {
    private fun yes(word: String, root: String) = assertTrue("$word ~ $root", SuffixMatcher.matches(word, root))
    private fun no(word: String, root: String) = assertFalse("$word !~ $root", SuffixMatcher.matches(word, root))

    @Test fun cekimliHallerEslesir() {
        yes("kedi", "kedi"); yes("kedimle", "kedi"); yes("kediler", "kedi"); yes("kedilerin", "kedi")
        yes("kedisinde", "kedi"); yes("köpeğim", "köpek"); yes("köpekler", "köpek"); yes("ağaçların", "ağaç")
        yes("ağacın", "ağaç"); yes("kebabı", "kebap"); yes("sahilde", "sahil"); yes("karlı", "kar")
        yes("denizdeki", "deniz"); yes("vapurla", "vapur"); yes("yaylada", "yayla"); yes("çayı", "çay")
    }

    @Test fun sahteOnEklerReddedilir() {
        no("karpuz", "kar"); no("kardeş", "kar"); no("ateş", "at"); no("çayır", "çay")
        no("kedisiz", "kedi"); no("denizci", "deniz"); no("köpekbalığı", "köpek")
    }

    @Test fun birlesikAdBasi() {
        assertTrue(SuffixMatcher.matchesCompoundHead("batımında", "batımı"))
        assertTrue(SuffixMatcher.matchesCompoundHead("günümde", "günü"))
        assertTrue(SuffixMatcher.matchesCompoundHead("pastası", "pastası"))
    }
}

class QueryParserTest {
    private val roots = mapOf(
        1 to "kedi", 2 to "köpek", 3 to "kar", 4 to "gün batımı", 5 to "deniz", 6 to "sahil",
        7 to "doğum günü pastası", 8 to "doğum günü", 9 to "martı", 10 to "at", 11 to "çay",
        12 to "kangal", 13 to "ayı", 14 to "sonbahar yaprakları", 15 to "fotoğraf makinesi",
        16 to "kart", 17 to "kartal", 18 to "yaşlı", 19 to "kadın", 20 to "kız çocuğu", 21 to "erkek",
        22 to "kırmızı", 23 to "araba", 24 to "dans", 25 to "koşan",
        // kişisel kavramlar (Yol 2): negatif kimlik, kullanıcının yazdığı ad
        -1 to "Boncuk", -2 to "annemin evi",
    )
    private val parser = QueryParser(
        QueryParser.buildLexicon(
            roots,
            synonyms = listOf(
                "tekir" to 1, "plaj" to 6, "kız" to 20, "küçük kız" to 20, "adam" to 21, "dans eden" to 24,
                "koşuyor" to 25,
            ),
            hypernyms = listOf("hayvan" to 1, "hayvan" to 2, "hayvan" to 9, "hayvan" to 10, "köpek" to 12),
        ),
        DateExpressionParser(ZoneOffset.UTC),
    )
    private val today = LocalDate.of(2026, 12, 17)

    private fun ids(q: String) = parser.parse(q, today).terms.map { it.conceptIds }

    // Yol 2: kişisel kavram adı Türkçe eklerle ve yumuşamayla tanınır.
    @Test fun kisiselKavramEkli() {
        assertEquals(listOf(setOf(-1), setOf(6)), ids("Boncuk'la sahilde"))
        assertEquals(listOf(setOf(-1)), ids("boncuğun fotoğrafları"))
        assertEquals(listOf(setOf(-2), setOf(3)), ids("annemin evinde kar"))
    }

    // Kullanıcının denediği sorgu: eskiden yalnızca "kadın -> kişi" tanınıyordu.
    @Test fun yasliKadinVeKucukKiz() =
        assertEquals(listOf(setOf(18), setOf(19), setOf(20)), ids("yaşlı kadın ve küçük kız"))
    @Test fun kizlarTekKelime() = assertEquals(listOf(setOf(20)), ids("kızlar"))
    @Test fun gencKadinSifatAtlanir() {
        val q = parser.parse("genç kadın", today)
        assertEquals(listOf(setOf(19)), q.terms.map { it.conceptIds })
        assertTrue(q.unknown.isEmpty())
    }
    @Test fun dansEden() = assertEquals(listOf(setOf(24), setOf(21)), ids("dans eden adam"))
    @Test fun kirmiziAraba() = assertEquals(listOf(setOf(22), setOf(23)), ids("kırmızı araba"))

    @Test fun tekKavram() = assertEquals(listOf(setOf(1)), ids("kedimle"))
    @Test fun ekliVeEsAnlamli() = assertEquals(listOf(setOf(1), setOf(6)), ids("Tekirim plajda"))
    @Test fun ustKavram() = assertEquals(listOf(setOf(1, 2, 9, 10)), ids("hayvanların fotoğrafları"))
    @Test fun ikiKelimelikKavram() = assertEquals(listOf(setOf(5), setOf(4)), ids("denizde gün batımında"))
    @Test fun enUzunEslesmeOnce() = assertEquals(listOf(setOf(7)), ids("doğum günü pastası"))
    @Test fun dogumGunu() = assertEquals(listOf(setOf(8)), ids("doğum günümde"))
    @Test fun kesmeIsareti() = assertEquals(listOf(setOf(2, 12)), ids("Köpeğim'in resimleri"))
    @Test fun buyukIharfi() = assertEquals(listOf(setOf(11)), ids("ÇAYI"))

    @Test fun tanınmayanKelime() {
        val p = parser.parse("zeplin ve kedi", today)
        assertEquals(listOf("zeplin"), p.unknown)
        assertEquals(listOf(setOf(1)), p.terms.map { it.conceptIds })
    }

    @Test fun martiAyDegil() {
        val p = parser.parse("martılar", today)
        assertEquals(listOf(setOf(9)), p.terms.map { it.conceptIds })
        assertNull(p.dateFilter)
    }

    @Test fun marttaAydir() {
        val p = parser.parse("martta kar", today)
        assertEquals(setOf(3), p.dateFilter?.months)
        assertEquals(listOf(setOf(3)), p.terms.map { it.conceptIds })
    }

    @Test fun gecenYaz() {
        val p = parser.parse("geçen yaz denizde", today)
        val f = assertNotNullAnd(p.dateFilter)
        assertEquals(LocalDate.of(2026, 6, 1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(), f.from)
        assertEquals(listOf(setOf(5)), p.terms.map { it.conceptIds })
    }

    @Test fun yilVeMevsim() {
        val f = assertNotNullAnd(parser.parse("2024'te kışın kar", today).dateFilter)
        assertEquals(setOf(12, 1, 2), f.months)
        assertTrue(f.accepts(LocalDate.of(2024, 1, 10).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(), ZoneOffset.UTC))
        assertFalse(f.accepts(LocalDate.of(2024, 7, 10).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(), ZoneOffset.UTC))
    }

    @Test fun dun() {
        val f = assertNotNullAnd(parser.parse("dün", today).dateFilter)
        assertTrue(f.accepts(LocalDate.of(2026, 12, 16).atTime(15, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), ZoneOffset.UTC))
        assertFalse(f.accepts(LocalDate.of(2026, 12, 17).atTime(1, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), ZoneOffset.UTC))
    }

    /** "köpek" hem kök hem kangal'ın üst kavramı: iki giriş birleşir, kangal fotoğrafları da gelir. */
    @Test fun kokVeUstKavramBirlesir() = assertEquals(listOf(setOf(2, 12)), ids("köpeklerim"))
    // "karda" = kar + da; "kart" yumuşaması (kard + a) seçilmemeli.
    @Test fun kardaKarDirKartDegil() = assertEquals(listOf(setOf(3), setOf(2, 12)), ids("karda köpek"))
    @Test fun kartaKarttir() = assertEquals(listOf(setOf(16)), ids("karta"))
    @Test fun kartalUzunKok() = assertEquals(listOf(setOf(17)), ids("kartalda"))
    @Test fun ayiKavramdir() = assertEquals(listOf(setOf(13)), ids("ayı"))
    @Test fun ocakAyiTarihtir() {
        val q = parser.parse("ocak ayı", today)
        assertTrue(q.terms.isEmpty())
        assertEquals(setOf(1), assertNotNullAnd(q.dateFilter).months)
    }
    @Test fun sonbaharYapraklariKavram() = assertEquals(listOf(setOf(14)), ids("sonbahar yaprakları"))
    @Test fun sonbaharTekBasinaTarih() = assertNotNull(parser.parse("sonbaharda", today).dateFilter)
    @Test fun fotografMakinesiDurmaKelimesiDegil() = assertEquals(listOf(setOf(15)), ids("fotoğraf makinesi"))

    @Test fun oneriler() = assertEquals(listOf("doğum günü", "doğum günü pastası"), parser.suggest("doğ"))

    private fun <T> assertNotNullAnd(v: T?): T { assertNotNull(v); return v!! }
}
