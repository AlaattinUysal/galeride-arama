package tr.ktu.fotobul.search

/**
 * Sözlük güdümlü Türkçe ek eşleştirici (kural tabanlı, model yok).
 *
 * Bir kelimenin bir köke ait olup olmadığını şöyle karar verir: kelime = kök (veya yumuşamış hali)
 * + geçerli isim ekleri zinciri. Kalan kısım bilinen eklere bölünemiyorsa eşleşme reddedilir;
 * böylece "kar" kökü "karpuz" veya "kardeş" ile eşleşmez ("puz", "deş" ek değildir).
 *
 * Ünlü uyumu bilerek esnek tutulmuştur (kullanıcı yazım hatalarına tolerans); ek kümesi
 * yalnızca isim çekim eklerini içerir.
 */
object SuffixMatcher {

    private val SUFFIXES: Set<String> = buildSet {
        // çoğul
        addAll(listOf("ler", "lar"))
        // iyelik
        addAll(listOf("m", "im", "ım", "um", "üm", "n", "in", "ın", "un", "ün", "i", "ı", "u", "ü"))
        addAll(listOf("si", "sı", "su", "sü", "leri", "ları"))
        addAll(listOf("miz", "mız", "muz", "müz", "imiz", "ımız", "umuz", "ümüz"))
        addAll(listOf("niz", "nız", "nuz", "nüz", "iniz", "ınız", "unuz", "ünüz"))
        // hal ekleri
        addAll(listOf("e", "a", "ye", "ya", "de", "da", "te", "ta", "den", "dan", "ten", "tan"))
        addAll(listOf("yi", "yı", "yu", "yü", "nin", "nın", "nun", "nün"))
        addAll(listOf("le", "la", "yle", "yla"))
        // kaynaştırma n'li biçimler (iyelikten sonra): kedisinde, batımında
        addAll(listOf("ne", "na", "nde", "nda", "nden", "ndan", "ni", "nı", "nu", "nü"))
        // -ki
        addAll(listOf("ki", "deki", "daki", "teki", "taki", "ndeki", "ndaki"))
        // -li (sahip olma): karlı, çiçekli
        addAll(listOf("li", "lı", "lu", "lü"))
    }
    private const val MAX_MORPHS = 4
    private const val MAX_SUFFIX_LEN = 5

    fun isSuffixChain(rest: String): Boolean = rest.isEmpty() || segment(rest, 0)

    private fun segment(s: String, depth: Int): Boolean {
        if (s.isEmpty()) return true
        if (depth >= MAX_MORPHS) return false
        for (len in minOf(MAX_SUFFIX_LEN, s.length) downTo 1) {
            if (s.substring(0, len) in SUFFIXES && segment(s.substring(len), depth + 1)) return true
        }
        return false
    }

    /** Ünsüz yumuşaması: köpek -> köpeğ(im), ağaç -> ağac(ı), kitap -> kitab(ı), kebap -> kebab(ı). */
    private fun softened(root: String): String? {
        if (root.length < 3) return null
        val soft = when (root.last()) {
            'k' -> if (root.endsWith("nk")) 'g' else 'ğ'
            'p' -> 'b'
            'ç' -> 'c'
            't' -> 'd'
            else -> return null
        }
        return root.dropLast(1) + soft
    }

    enum class Match { NONE, SOFTENED, DIRECT }

    /**
     * Eşleşmenin türü. DIRECT: kök aynen korunmuş ("karda" = kar + da). SOFTENED: yalnızca ünsüz
     * yumuşamasıyla ("köpeğim"). Ayrıştırıcı DIRECT'i öne alır; yoksa "karda" yanlışlıkla
     * "kart" → "kard" + "a" diye çözülür (Türkçede "karta" olur).
     */
    fun match(word: String, root: String): Match {
        if (word == root) return Match.DIRECT
        if (word.length > root.length && word.startsWith(root) &&
            isSuffixChain(word.substring(root.length))
        ) return Match.DIRECT
        val soft = softened(root) ?: return Match.NONE
        if (word.length > soft.length && word.startsWith(soft)) {
            val rest = word.substring(soft.length)
            if (rest[0] in TurkishText.VOWELS && isSuffixChain(rest)) return Match.SOFTENED
        }
        return Match.NONE
    }

    /** [word], [root] köküne ekler getirilmiş hali mi? Eşleşirse true. */
    fun matches(word: String, root: String): Boolean = match(word, root) != Match.NONE

    /**
     * Birleşik adın son kelimesi için ("gün batımı", "doğum günü"): tamlama eki düşmüş tabanı da dener.
     * "günümde" -> "gün" + "üm" + "de".
     */
    fun matchesCompoundHead(word: String, head: String): Boolean {
        if (matches(word, head)) return true
        val base = when {
            head.length > 4 && (head.endsWith("sı") || head.endsWith("si") || head.endsWith("su") || head.endsWith("sü")) ->
                head.dropLast(2)
            head.length > 3 && head.last() in "ıiuü" -> head.dropLast(1)
            else -> return false
        }
        return matches(word, base)
    }
}
