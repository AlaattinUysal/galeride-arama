package tr.ktu.fotobul.search

import java.time.LocalDate

/** Sözlükteki aranabilir bir ifade: kök, eş anlamlı ya da üst kavram. */
data class Lexeme(
    val tokens: List<String>,
    val conceptIds: Set<Int>,
    /** Kullanıcıya gösterilecek açıklama: "kedi", "tekir → kedi", "hayvan (10 kavram)". */
    val label: String,
)

/** Sorgudaki tanınmış bir kavram terimi (kendi içinde VEYA, terimler arasında VE). */
data class QueryTerm(val text: String, val label: String, val conceptIds: Set<Int>)

data class ParsedQuery(
    val terms: List<QueryTerm>,
    val unknown: List<String>,
    val dateFilter: DateFilter?,
    val dateLabels: List<String>,
) {
    val isEmpty get() = terms.isEmpty() && dateFilter == null
}

/**
 * Türkçe sorguyu kavramlara ayırır. Tamamen kural tabanlıdır; arama anında hiçbir model çalışmaz.
 *
 * Algoritma: soldan sağa, her konumda en uzun eşleşen sözlük ifadesi seçilir ("gün batımında"
 * tek kelime "gün"den önce iki kelimelik "gün batımı" olarak denenir). Son kelime eklerle
 * eşleşebilir; tam eşleşme ve daha uzun kök önceliklidir. Tarih ifadeleri ve dolgu kelimeleri
 * ("fotoğrafları", "ile", "bir") ayrıca ele alınır; kalan kelimeler "tanınmadı" olarak raporlanır.
 */
class QueryParser(lexicon: List<Lexeme>, private val dates: DateExpressionParser = DateExpressionParser()) {

    private val byFirstToken: Map<String, List<Lexeme>> =
        lexicon.filter { it.tokens.size > 1 }.groupBy { it.tokens.first() }
    private val singles: List<Lexeme> = lexicon.filter { it.tokens.size == 1 }
    private val maxLen = lexicon.maxOfOrNull { it.tokens.size } ?: 1

    private val stopWords = setOf(
        "ve", "ile", "veya", "ya", "yada", "bir", "bu", "şu", "o", "de", "da", "ki", "için", "gibi",
        "olan", "olduğu", "en", "çok", "az", "ben", "benim", "biz", "bizim", "sen", "senin", "onun",
        "göster", "bul", "getir", "ara", "tüm", "bütün", "hepsi", "var", "ait", "iki", "üç", "birkaç",
        "içinde", "yanında", "önünde", "arkasında", "üstünde", "altında", "üzerinde", "eski", "yeni",
        // sıfat ve yardımcı fiiller: "küçük kız", "genç kadın", "dans eden" (anlamı kavramın kendisi taşır)
        "küçük", "büyük", "genç", "eden", "yapan", "ediyor", "yapıyor",
    )
    private val stopRoots = listOf("fotoğraf", "foto", "resim", "görüntü", "görsel", "kare", "şey")

    private fun isStop(token: String) =
        token in stopWords || stopRoots.any { SuffixMatcher.matches(token, it) }

    private data class Candidate(val lexeme: Lexeme, val score: Int)

    private fun matchAt(tokens: List<String>, i: Int): Pair<Int, List<Lexeme>>? {
        for (n in minOf(maxLen, tokens.size - i) downTo 2) {
            val found = byFirstToken[tokens[i]].orEmpty().filter { lx ->
                lx.tokens.size == n &&
                    (1 until n - 1).all { k -> tokens[i + k] == lx.tokens[k] } &&
                    SuffixMatcher.matchesCompoundHead(tokens[i + n - 1], lx.tokens.last())
            }
            if (found.isNotEmpty()) return n to found
        }
        val word = tokens[i]
        val cands = singles.mapNotNull { lx ->
            val root = lx.tokens[0]
            // Öncelik: tam kelime > kök aynen + ek > yumuşamış kök + ek; eşitlikte uzun kök.
            when {
                word == root -> Candidate(lx, 1000 + root.length)
                else -> when (SuffixMatcher.match(word, root)) {
                    SuffixMatcher.Match.DIRECT -> Candidate(lx, 500 + root.length)
                    SuffixMatcher.Match.SOFTENED -> Candidate(lx, root.length)
                    SuffixMatcher.Match.NONE -> null
                }
            }
        }
        if (cands.isEmpty()) return null
        val best = cands.maxOf { it.score }
        return 1 to cands.filter { it.score == best }.map { it.lexeme }
    }

    fun parse(query: String, today: LocalDate = LocalDate.now()): ParsedQuery {
        val tokens = TurkishText.tokens(query)
        val terms = mutableListOf<QueryTerm>()
        val unknown = mutableListOf<String>()
        var date: DateFilter? = null
        val dateLabels = mutableListOf<String>()

        var i = 0
        while (i < tokens.size) {
            val concept = matchAt(tokens, i)
            if (concept != null) {
                val (n, lexemes) = concept
                terms += QueryTerm(
                    text = tokens.subList(i, i + n).joinToString(" "),
                    label = lexemes.joinToString(" / ") { it.label },
                    conceptIds = lexemes.flatMap { it.conceptIds }.toSet(),
                )
                i += n
                continue
            }
            val d = dates.match(tokens, i, today)
            if (d != null) {
                date = date?.and(d.filter) ?: d.filter
                dateLabels += d.label
                i += d.consumed
                continue
            }
            if (!isStop(tokens[i])) unknown += tokens[i]
            i++
        }
        return ParsedQuery(terms, unknown, date, dateLabels)
    }

    /** Otomatik tamamlama: yazılmakta olan son kelimeyle başlayan sözlük ifadeleri. */
    fun suggest(prefix: String, limit: Int = 8): List<String> {
        val p = TurkishText.normalize(prefix)
        if (p.isEmpty()) return emptyList()
        return (singles + byFirstToken.values.flatten())
            .map { it.tokens.joinToString(" ") }
            .filter { it.startsWith(p) && it != p }
            .distinct()
            .sortedWith(compareBy({ it.length }, { it }))
            .take(limit)
    }

    companion object {
        /** Kavram kökleri, eş anlamlılar ve üst kavramlardan sözlük ifadelerini kurar. */
        fun buildLexicon(
            roots: Map<Int, String>,
            synonyms: List<Pair<String, Int>>,
            hypernyms: List<Pair<String, Int>>,
        ): List<Lexeme> {
            // Aynı yazılış birden çok kaynakta olabilir: "köpek" hem kök hem de kangal/pitbull'un üst
            // kavramıdır. Böyle girişler tek sözcükte birleştirilir (kavram kümeleri birleşimi), yoksa
            // ayrıştırıcı ikisinden birini rastgele seçerdi.
            val ids = LinkedHashMap<List<String>, MutableSet<Int>>()
            val labels = HashMap<List<String>, String>()
            fun add(text: String, conceptIds: Collection<Int>, label: String) {
                val tokens = TurkishText.tokens(text)
                if (tokens.isEmpty()) return
                ids.getOrPut(tokens) { LinkedHashSet() } += conceptIds
                labels.putIfAbsent(tokens, label)
            }
            roots.forEach { (id, root) -> add(root, listOf(id), root) }
            synonyms.groupBy({ it.first }, { it.second }).forEach { (word, cs) ->
                add(word, cs, "$word → " + cs.joinToString { roots[it] ?: "?" })
            }
            hypernyms.groupBy({ it.first }, { it.second }).forEach { (parent, cs) ->
                add(parent, cs, "$parent (${cs.size} kavram)")
            }
            val rootTokens = roots.values.mapTo(HashSet()) { TurkishText.tokens(it) }
            return ids.map { (tokens, cs) ->
                val label = labels.getValue(tokens)
                val merged = tokens in rootTokens && cs.size > 1
                Lexeme(tokens, cs, if (merged) "$label (+${cs.size - 1} alt kavram)" else label)
            }
        }
    }
}
