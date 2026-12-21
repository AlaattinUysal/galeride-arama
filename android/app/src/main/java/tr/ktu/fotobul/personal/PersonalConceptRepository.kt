package tr.ktu.fotobul.personal

import tr.ktu.fotobul.data.VectorCodec
import tr.ktu.fotobul.data.dictionary.DictionaryRepository
import tr.ktu.fotobul.data.index.CustomConceptEntity
import tr.ktu.fotobul.data.index.CustomExampleEntity
import tr.ktu.fotobul.data.index.IndexDatabase
import tr.ktu.fotobul.data.index.TagRejectionEntity
import tr.ktu.fotobul.ml.Concept
import tr.ktu.fotobul.ml.ConceptTagger
import tr.ktu.fotobul.search.TurkishText

/**
 * Önizleme sonucu: eşleşecek fotoğraflar (en benzerden, örnekler dahil) ve bu turda kullanıcıya "Bunlar da X mi?"
 * diye sorulacak fotoğraflar (henüz sorulmamış en benzerler).
 */
data class PersonalPreview(val photoIds: List<Long>, val questions: List<Long>, val examples: Int)

/**
 * Yol 2: örnek fotoğrafla kişisel kavram ekleme, silme ve geri bildirim.
 *
 * Hiçbir aşamada model çalışmaz. Kavram vektörü, örnek fotoğrafların indekslemede zaten hesaplanmış vektörlerinin
 * ortalamasından galerinin ortalama vektörü çıkarılarak bulunur ("merkezli" yöntem); galerideki fotoğraflar bu vektörle iç çarpımla karşılaştırılır ve z-kalibrasyonu ile eşiklenir.
 * Kişisel kavramlar sözlük kavramlarıyla aynı indekse (photo_tag) negatif kimlikle yazılır; böylece arama, Türkçe
 * ek çözümleme ("Boncuk'la") ve yeni fotoğrafların etiketlenmesi değişmeden çalışır.
 */
class PersonalConceptRepository(
    private val index: IndexDatabase,
    private val dictionary: DictionaryRepository,
) {
    private val dao get() = index.dao()
    private val custom get() = index.customDao()

    class NameTakenException(name: String) : IllegalArgumentException("\"$name\" adında bir kavram zaten var")

    /**
     * Kaydetmeden önce: bu olumlu/olumsuz örneklerle kavram hangi fotoğraflarla eşleşir ve sıradaki onay turunda
     * hangi fotoğraflar sorulmalı? Telefondaki etiketleme kuralının aynısı: z >= MIN_Z, kardeşlerden yeterince
     * ayrık, olumsuz rakipten daha yakın; olumlu örnekler her zaman, olumsuzlar hiçbir zaman.
     */
    suspend fun preview(name: String, group: String, positives: List<Long>, negatives: List<Long>): PersonalPreview {
        val all = allVectors()
        val center = PersonalConceptMath.mean(all.values)
        val proto = PersonalConceptMath.prototype(positives.mapNotNull { all[it] }, emptyList(), center)
        val rival = PersonalConceptMath.negativeRival(negatives.mapNotNull { all[it] }, center)
        val ids = all.keys.toList()
        val scores = FloatArray(ids.size) { ConceptTagger.dot(all.getValue(ids[it]), proto) }
        val (mean, std) = PersonalConceptMath.calibrate(scores)
        val key = groupKey(group)
        val siblings = if (key.isEmpty()) emptyList()
        else dictionary.get().concepts.filter { it.personal && it.rivalGroup == key && it.root != name.trim() }
        val pos = positives.toSet()
        val neg = negatives.toSet()
        fun passes(i: Int): Boolean {
            val v = all.getValue(ids[i])
            val sibling = siblings.maxOfOrNull { ConceptTagger.dot(v, it.vector) } ?: Float.NEGATIVE_INFINITY
            return sibling - scores[i] <= -PersonalConceptMath.SIBLING_MARGIN &&
                PersonalConceptMath.beatsNegative(v, scores[i], rival)
        }
        val z = FloatArray(ids.size) { (scores[it] - mean) / std }
        val byScore = ids.indices.sortedByDescending { scores[it] }
        val hits = byScore.filter {
            ids[it] in pos || (ids[it] !in neg && z[it] >= PersonalConceptMath.MIN_Z && passes(it))
        }
        // Benzetimdeki gibi: sorulmamış, z >= SUGGEST_Z olan en benzerler (eşiği geçenler de sorulur; "evet"
        // cevabı kavramı güçlendirir, "hayır" cevabı olumsuz rakibi besler).
        val questions = byScore.filter {
            ids[it] !in pos && ids[it] !in neg && z[it] >= PersonalConceptMath.SUGGEST_Z
        }.take(PersonalConceptMath.QUESTIONS_PER_ROUND)
        return PersonalPreview(hits.map { ids[it] }, questions.map { ids[it] }, pos.size)
    }

    /** Kavramı kaydeder; onay turlarındaki "hayır" cevapları [negatives] olumsuz örnek ve red kaydı olur. */
    suspend fun create(name: String, group: String, positives: List<Long>, negatives: List<Long> = emptyList()): Long {
        val clean = name.trim()
        require(TurkishText.tokens(clean).isNotEmpty()) { "Kavram adı boş olamaz" }
        require(positives.size >= PersonalConceptMath.MIN_EXAMPLES) {
            "En az ${PersonalConceptMath.MIN_EXAMPLES} örnek fotoğraf seç"
        }
        if (custom.concepts().any { TurkishText.normalize(it.name) == TurkishText.normalize(clean) }) {
            throw NameTakenException(clean)
        }
        val cal = calibration(positives, emptyList())
        val id = custom.create(
            CustomConceptEntity(name = clean, groupName = group.trim(), mean = cal.mean, std = cal.std,
                center = VectorCodec.encode(cal.center), createdAt = System.currentTimeMillis()),
            positives,
        )
        val now = System.currentTimeMillis()
        val neg = negatives.filter { it !in positives }
        if (neg.isNotEmpty()) {
            custom.insertExamples(neg.map { CustomExampleEntity(id, it, positive = false) })
            neg.forEach { custom.insertRejection(TagRejectionEntity(it, -id.toInt(), now)) }
        }
        refresh(groupKey(group), -id.toInt())
        return id
    }

    suspend fun delete(id: Long) {
        val c = custom.concepts().firstOrNull { it.id == id } ?: return
        custom.deleteConcept(id)
        custom.deleteTagsOfConcept(-id.toInt())
        custom.deleteRejectionsOfConcept(-id.toInt())
        refresh(groupKey(c.groupName), null)
    }

    /**
     * Geri bildirim: "bu fotoğraf X değil". Fotoğraf o kavramın sonuçlarından kalıcı olarak çıkar.
     * Kişisel kavramda fotoğraf ayrıca olumsuz örnek olur ve kavram yeniden hesaplanır.
     */
    suspend fun reject(photoId: Long, conceptId: Int) {
        custom.insertRejection(TagRejectionEntity(photoId, conceptId, System.currentTimeMillis()))
        if (conceptId >= 0) return
        val id = (-conceptId).toLong()
        val c = custom.concepts().firstOrNull { it.id == id } ?: return
        custom.insertExamples(listOf(CustomExampleEntity(id, photoId, positive = false)))
        val ex = custom.examplesOf(id)
        val cal = calibration(ex.filter { it.positive }.map { it.photoId }, ex.filter { !it.positive }.map { it.photoId })
        custom.updateCalibration(id, cal.mean, cal.std, VectorCodec.encode(cal.center))
        refresh(groupKey(c.groupName), conceptId)
    }

    private class Calibration(val mean: Float, val std: Float, val center: FloatArray)

    private suspend fun calibration(positives: List<Long>, negatives: List<Long>): Calibration {
        val all = allVectors()
        val center = PersonalConceptMath.mean(all.values)
        val proto = PersonalConceptMath.prototype(positives.mapNotNull { all[it] }, negatives.mapNotNull { all[it] }, center)
        val scores = FloatArray(all.size)
        var i = 0
        for (v in all.values) scores[i++] = ConceptTagger.dot(v, proto)
        val (mean, std) = PersonalConceptMath.calibrate(scores)
        return Calibration(mean, std, center)
    }

    /**
     * Sözlüğü yeniden yükler ve değişen kavramın (ve kardeşlerinin) etiketlerini saklı vektörlerden yeniden yazar.
     * Kardeşler de yenilenir, çünkü "en yakın kardeş" kararı yeni kavramla değişebilir.
     */
    private suspend fun refresh(groupKey: String, conceptId: Int?) {
        dictionary.invalidate()
        val targets = dictionary.get().concepts.filter {
            it.personal && (it.id == conceptId || (groupKey.isNotEmpty() && it.rivalGroup == groupKey))
        }
        if (targets.isEmpty()) return
        val tagger = ConceptTagger(targets)
        val tags = allVectors().flatMap { (id, v) -> tagger.tag(id, v) }
        targets.forEach { custom.deleteTagsOfConcept(it.id) }
        tags.chunked(500).forEach { dao.insertTags(it) }
    }

    private suspend fun allVectors(): Map<Long, FloatArray> {
        val out = LinkedHashMap<Long, FloatArray>()
        var offset = 0
        while (true) {
            val page = dao.vectorPage(PAGE, offset)
            page.forEach { out[it.id] = VectorCodec.decode(it.vector) }
            if (page.size < PAGE) break
            offset += PAGE
        }
        return out
    }

    companion object {
        const val CATEGORY = "kişisel"
        private const val PAGE = 500

        fun groupKey(group: String): String =
            TurkishText.normalize(group).let { if (it.isEmpty()) "" else "kişisel:$it" }

        /** Kayıtlı kişisel kavramları, örnek fotoğrafların saklı vektörlerinden kurar (model yok). */
        suspend fun load(index: IndexDatabase): List<Concept> {
            val custom = index.customDao()
            val concepts = custom.concepts()
            if (concepts.isEmpty()) return emptyList()
            val examples = custom.examples().groupBy { it.conceptId }
            val ids = examples.values.flatten().map { it.photoId }.distinct()
            val vectors = ids.chunked(500).flatMap { index.dao().photoVectors(it) }
                .associate { it.id to VectorCodec.decode(it.vector) }
            return concepts.mapNotNull { c ->
                val ex = examples[c.id].orEmpty()
                val pos = ex.filter { it.positive }.mapNotNull { vectors[it.photoId] }
                if (pos.isEmpty()) return@mapNotNull null
                val neg = ex.filter { !it.positive }.mapNotNull { vectors[it.photoId] }
                val center = VectorCodec.decode(c.center)
                Concept(
                    id = -c.id.toInt(), root = c.name, category = CATEGORY,
                    vector = PersonalConceptMath.prototype(pos, neg, center), mean = c.mean, std = c.std,
                    rivalGroup = groupKey(c.groupName), minZ = PersonalConceptMath.MIN_Z, minScore = -1f,
                    rivalGap = -PersonalConceptMath.SIBLING_MARGIN,
                    negativeVector = PersonalConceptMath.negativeRival(neg, center),
                )
            }
        }
    }
}
