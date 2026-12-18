package tr.ktu.fotobul.data.dictionary

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tr.ktu.fotobul.data.VectorCodec
import tr.ktu.fotobul.ml.Concept
import tr.ktu.fotobul.ml.ConceptTagger
import tr.ktu.fotobul.search.CategoryRule
import tr.ktu.fotobul.search.QueryParser
import tr.ktu.fotobul.search.SearchSettings

/** Sözlüğü bir kez belleğe yükler; etiketleyici ve sorgu ayrıştırıcıyı buradan verir. */
class DictionaryRepository(private val db: DictionaryDatabase) {

    class Loaded(
        val concepts: List<Concept>,
        val tagger: ConceptTagger,
        val parser: QueryParser,
        val version: Int,
        /** Rakip grubu kuralının izin verdiği en büyük fark (bilgisayarda eşiklerle birlikte seçilir). */
        val maxRivalGap: Float,
    ) {
        val byId: Map<Int, Concept> = concepts.associateBy { it.id }
        val categoryRule = CategoryRule(concepts)
    }

    private val mutex = Mutex()
    private var loaded: Loaded? = null

    suspend fun get(): Loaded = mutex.withLock {
        loaded ?: load().also { loaded = it }
    }

    private suspend fun load(): Loaded {
        val dao = db.dao()
        val concepts = dao.concepts().map {
            Concept(
                it.id, it.root, it.category, VectorCodec.decode(it.vector), it.mean, it.std,
                it.rivalGroup, it.minZ, it.minScore,
            )
        }
        val lexicon = QueryParser.buildLexicon(
            roots = concepts.associate { it.id to it.root },
            synonyms = dao.synonyms().map { it.word to it.conceptId },
            hypernyms = dao.hypernyms().map { it.parent to it.conceptId },
        )
        val version = dao.meta("surum")?.toIntOrNull() ?: DictionaryDatabase.VERSION
        val gap = dao.meta("rakip_farki")?.toFloatOrNull() ?: SearchSettings.DEFAULT_RIVAL_GAP
        return Loaded(concepts, ConceptTagger(concepts), QueryParser(lexicon), version, gap)
    }
}
