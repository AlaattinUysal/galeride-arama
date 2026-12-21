package tr.ktu.fotobul.data.dictionary

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tr.ktu.fotobul.data.VectorCodec
import tr.ktu.fotobul.data.index.IndexDatabase
import tr.ktu.fotobul.ml.Concept
import tr.ktu.fotobul.ml.ConceptTagger
import tr.ktu.fotobul.personal.PersonalConceptRepository
import tr.ktu.fotobul.search.CategoryRule
import tr.ktu.fotobul.search.ColorBinding
import tr.ktu.fotobul.search.QueryParser
import tr.ktu.fotobul.search.SearchSettings

/**
 * Sözlüğü bir kez belleğe yükler; etiketleyici ve sorgu ayrıştırıcıyı buradan verir.
 * Kullanıcının kişisel kavramları (Yol 2, negatif kimlik) sözlük kavramlarıyla birlikte yüklenir;
 * kişisel kavram değişince [invalidate] ile yeniden yüklenir.
 */
class DictionaryRepository(private val db: DictionaryDatabase, private val index: IndexDatabase) {

    class Loaded(
        val concepts: List<Concept>,
        val tagger: ConceptTagger,
        val parser: QueryParser,
        val version: Int,
        /** Rakip grubu kuralının izin verdiği en büyük fark (bilgisayarda eşiklerle birlikte seçilir). */
        val maxRivalGap: Float,
        /** Renk + nesne bağlamada baskın renk farkı ve ölçütü (bkz. ml/scripts/renk_baglama.py). */
        colorGap: Float = 0f,
        colorUseZ: Boolean = false,
        colorBindingOn: Boolean = true,
    ) {
        val byId: Map<Int, Concept> = concepts.associateBy { it.id }
        val categoryRule = CategoryRule(concepts)
        val colorBinding = ColorBinding(concepts, colorGap, colorUseZ, colorBindingOn)
    }

    private val mutex = Mutex()
    private var loaded: Loaded? = null

    suspend fun get(): Loaded = mutex.withLock {
        loaded ?: load().also { loaded = it }
    }

    suspend fun invalidate() = mutex.withLock { loaded = null }

    private suspend fun load(): Loaded {
        val dao = db.dao()
        val dictionaryConcepts = dao.concepts().map {
            Concept(
                it.id, it.root, it.category, VectorCodec.decode(it.vector), it.mean, it.std,
                it.rivalGroup, it.minZ, it.minScore,
            )
        }
        val concepts = dictionaryConcepts + PersonalConceptRepository.load(index)
        val lexicon = QueryParser.buildLexicon(
            roots = concepts.associate { it.id to it.root },
            synonyms = dao.synonyms().map { it.word to it.conceptId },
            hypernyms = dao.hypernyms().map { it.parent to it.conceptId },
        )
        val version = dao.meta("surum")?.toIntOrNull() ?: DictionaryDatabase.VERSION
        val gap = dao.meta("rakip_farki")?.toFloatOrNull() ?: SearchSettings.DEFAULT_RIVAL_GAP
        val colorGap = dao.meta("renk_farki")?.toFloatOrNull() ?: 0f
        val colorRule = dao.meta("renk_olcut")
        return Loaded(
            concepts, ConceptTagger(concepts), QueryParser(lexicon), version, gap,
            colorGap, colorUseZ = colorRule == "z", colorBindingOn = colorRule != "yok",
        )
    }
}
