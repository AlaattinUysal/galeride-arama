package tr.ktu.fotobul.search

import java.util.Locale

/** Türkçe metin normalleştirme: Türkçe küçük harf (I->ı, İ->i), şapkalı harfler, kesme işareti, noktalama. */
object TurkishText {
    private val TR: Locale = Locale.forLanguageTag("tr")
    private val APOSTROPHES = Regex("['’`´]")
    private val NON_WORD = Regex("[^a-zçğıöşü0-9 ]")
    private val SPACES = Regex("\\s+")

    fun normalize(text: String): String =
        text.lowercase(TR)
            .replace('â', 'a').replace('î', 'i').replace('û', 'u')
            .replace(APOSTROPHES, "") // "Boncuk'la" -> "boncukla"
            .replace(NON_WORD, " ")
            .replace(SPACES, " ")
            .trim()

    fun tokens(text: String): List<String> = normalize(text).split(' ').filter { it.isNotEmpty() }

    const val VOWELS = "aeıioöuü"
}
