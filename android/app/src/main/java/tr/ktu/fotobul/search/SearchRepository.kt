package tr.ktu.fotobul.search

import android.net.Uri
import tr.ktu.fotobul.data.VectorCodec
import tr.ktu.fotobul.data.dictionary.DictionaryRepository
import tr.ktu.fotobul.data.index.CustomConceptDao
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
    private val custom: CustomConceptDao,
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
        val colors = dict.colorBinding
        val terms = parsed.terms
        val queryConcepts = terms.flatMapTo(HashSet()) { it.conceptIds }

        // Renk + nesne bağlama: renk terimi, ardından gelen (renk olmayan) terime bağlanır ("kırmızı araba").
        val boundTo: Map<Int, Int> = (0 until terms.size - 1)
            .filter { t -> colors.isColorTerm(terms[t].conceptIds) && !colors.isColorTerm(terms[t + 1].conceptIds) }
            .associateWith { it + 1 }

        // 0) Kullanıcı geri bildirimi: "bu fotoğraf X değil" denenler çıkar; kişisel kavramın kullanıcının seçtiği
        //    örnek fotoğrafları her zaman sonuçtadır (kullanıcı onaylı).
        val rejected = custom.rejections(queryConcepts.toList()).mapTo(HashSet()) { it.photoId to it.conceptId }
        val personalIds = queryConcepts.filter { it < 0 }
        val forced: Map<Int, List<Long>> = if (personalIds.isEmpty()) emptyMap() else
            custom.positiveExamples(personalIds.map { -it.toLong() })
                .groupBy({ -it.conceptId.toInt() }, { it.photoId })
                .mapValues { (cid, photos) -> photos.filter { (it to cid) !in rejected } }

        // 1) İndeksten adaylar: her kavram kendi eşiğiyle (z ve ham skor). Rakip kuralı sonra.
        //    Bağlı renk terimleri indeksten değil, nesne teriminin adaylarından değerlendirilir.
        val hitsPerTerm = terms.mapIndexed { t, term ->
            if (t in boundTo) return@mapIndexed emptyList()
            val ids = term.conceptIds.toList()
            val lowest = ids.mapNotNull { dict.byId[it]?.minZ }.minOrNull() ?: return@mapIndexed emptyList()
            dao.tagHits(ids, lowest).filter { h ->
                dict.byId[h.conceptId]?.accepts(h.score, h.z) == true && (h.photoId to h.conceptId) !in rejected
            }
        }
        val candidates = hitsPerTerm.flatten().mapTo(HashSet()) { it.photoId }
        if (candidates.isEmpty() && forced.isEmpty()) return emptyList<SearchResultItem>() to emptyList()

        // 2) Sorgu-duyarlı kategori kuralı: aday fotoğrafların saklı vektörleriyle (model yok).
        val vectors = candidates.toList().chunked(500)
            .flatMap { dao.photoVectors(it) }
            .associate { it.id to VectorCodec.decode(it.vector) }

        val bestPerTerm: MutableList<MutableMap<Long, Float>> = hitsPerTerm.mapTo(ArrayList()) { hits ->
            val best = HashMap<Long, Float>()
            for (hit in hits) {
                val v = vectors[hit.photoId] ?: continue
                if (!rule.passes(v, hit.conceptId, queryConcepts, dict.maxRivalGap)) continue
                best[hit.photoId] = maxOf(best[hit.photoId] ?: Float.NEGATIVE_INFINITY, hit.z)
            }
            best
        }
        // 3) Bağlı renk: nesnenin bulunduğu fotoğraflardan, istenen rengin baskın olduğu fotoğraflar.
        for ((t, obj) in boundTo) {
            val colorId = terms[t].conceptIds.first()
            bestPerTerm[t] = bestPerTerm[obj].filterKeys { id ->
                vectors[id]?.let { colors.isDominant(it, colorId) } == true
            }.toMutableMap()
        }
        terms.forEachIndexed { t, term ->
            for (cid in term.conceptIds) for (pid in forced[cid].orEmpty()) {
                bestPerTerm[t][pid] = maxOf(bestPerTerm[t][pid] ?: Float.NEGATIVE_INFINITY, FORCED_Z)
            }
        }

        val matched = HashMap<Long, Int>()
        val score = HashMap<Long, Float>()
        for (best in bestPerTerm) {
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

    private companion object {
        /** Örnek fotoğrafların sıralama skoru: kullanıcı onaylı olduğu için en üstte. */
        const val FORCED_Z = 10f
    }

    private fun PhotoRef.toItem(score: Float, matched: Int) =
        SearchResultItem(id, Uri.parse(uri), takenAt, score, matched)
}
