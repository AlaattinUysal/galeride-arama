package tr.ktu.fotobul.search

import android.net.Uri
import tr.ktu.fotobul.data.VectorCodec
import tr.ktu.fotobul.data.dictionary.DictionaryRepository
import tr.ktu.fotobul.data.index.IndexDao
import tr.ktu.fotobul.data.index.PhotoRef

data class SearchResultItem(
    val photoId: Long,
    val uri: Uri,
    val takenAt: Long,
    val score: Float,
    val matchedTerms: Int,
)

data class SearchOutcome(
    val query: ParsedQuery,
    /** Sorgudaki tüm kavram terimlerini içeren fotoğraflar. */
    val results: List<SearchResultItem>,
    /** Çok terimli sorguda terimlerin yalnızca bir kısmını içerenler (ayrı bölümde gösterilir). */
    val partialResults: List<SearchResultItem>,
    val elapsedMs: Long,
)

/**
 * Türkçe arama. Arama anında hiçbir ML modeli çalışmaz: sorgu kurallarla kavramlara ayrılır,
 * önceden hazırlanmış photo_tag indeksinde SQL sorgusu yapılır; aday fotoğraflar için kategori
 * kuralı saklı vektörler üzerinde iç çarpımla denetlenir.
 */
class SearchRepository(
    private val dao: IndexDao,
    private val dictionary: DictionaryRepository,
) {
    suspend fun parse(query: String): ParsedQuery = dictionary.get().parser.parse(query)

    suspend fun suggest(prefix: String): List<String> = dictionary.get().parser.suggest(prefix)

    suspend fun search(query: String, settings: SearchSettings = SearchSettings()): SearchOutcome {
        val t0 = System.nanoTime()
        val parsed = parse(query)
        val date = parsed.dateFilter

        val (full, partial) = when {
            parsed.terms.isEmpty() && date == null -> emptyList<SearchResultItem>() to emptyList()
            parsed.terms.isEmpty() -> {
                val refs = if (date!!.from != null || date.to != null)
                    dao.photosBetween(date.from ?: 0L, date.to ?: Long.MAX_VALUE) else dao.allPhotoRefs()
                refs.filter { date.accepts(it.takenAt) }.map { it.toItem(0f, 0) } to emptyList()
            }
            else -> byConcepts(parsed, settings)
        }
        val elapsed = (System.nanoTime() - t0) / 1_000_000
        return SearchOutcome(parsed, full.take(settings.maxResults), partial.take(settings.maxResults), elapsed)
    }

    private suspend fun byConcepts(
        parsed: ParsedQuery,
        s: SearchSettings,
    ): Pair<List<SearchResultItem>, List<SearchResultItem>> {
        val dict = dictionary.get()
        val rule = dict.categoryRule
        val queryConcepts = parsed.terms.flatMapTo(HashSet()) { it.conceptIds }

        // 1) İndeksten adaylar: her kavram kendi eşiğiyle (z ve ham skor). Rakip kuralı sonra.
        val hitsPerTerm = parsed.terms.map { term ->
            val ids = term.conceptIds.toList()
            val lowest = ids.mapNotNull { dict.byId[it]?.minZ }.minOrNull() ?: return@map emptyList()
            dao.tagHits(ids, lowest).filter { h -> dict.byId[h.conceptId]?.accepts(h.score, h.z) == true }
        }
        val candidates = hitsPerTerm.flatten().mapTo(HashSet()) { it.photoId }
        if (candidates.isEmpty()) return emptyList<SearchResultItem>() to emptyList()

        // 2) Sorgu-duyarlı kategori kuralı: aday fotoğrafların saklı vektörleriyle (model yok).
        val vectors = candidates.toList().chunked(500)
            .flatMap { dao.photoVectors(it) }
            .associate { it.id to VectorCodec.decode(it.vector) }

        val matched = HashMap<Long, Int>()
        val score = HashMap<Long, Float>()
        for (hits in hitsPerTerm) {
            val best = HashMap<Long, Float>()
            for (hit in hits) {
                val v = vectors[hit.photoId] ?: continue
                if (!rule.passes(v, hit.conceptId, queryConcepts, dict.maxRivalGap)) continue
                best[hit.photoId] = maxOf(best[hit.photoId] ?: Float.NEGATIVE_INFINITY, hit.z)
            }
            best.forEach { (id, z) ->
                matched[id] = (matched[id] ?: 0) + 1
                score[id] = (score[id] ?: 0f) + z
            }
        }
        if (matched.isEmpty()) return emptyList<SearchResultItem>() to emptyList()

        val all = parsed.terms.size
        val items = matched.keys.toList().chunked(500).flatMap { dao.photoRefs(it) }
            .filter { parsed.dateFilter?.accepts(it.takenAt) ?: true }
            .map { it.toItem(score.getValue(it.id), matched.getValue(it.id)) }
            .sortedWith(compareByDescending<SearchResultItem> { it.matchedTerms }.thenByDescending { it.score })
        return items.filter { it.matchedTerms == all } to items.filter { it.matchedTerms < all }
    }

    private fun PhotoRef.toItem(score: Float, matched: Int) =
        SearchResultItem(id, Uri.parse(uri), takenAt, score, matched)
}
