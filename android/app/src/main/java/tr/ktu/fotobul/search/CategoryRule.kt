package tr.ktu.fotobul.search

import tr.ktu.fotobul.ml.Concept
import tr.ktu.fotobul.ml.ConceptTagger

/**
 * Sorgu-duyarlı rakip grubu karşılaştırması.
 *
 * Bir fotoğraf [conceptId] etiketini ancak aynı rakip grubundaki (birbirini dışlayan kavramlar, ör.
 * kedi/köpek/at) en iyi kavramdan en fazla [maxGap] kadar geride kalıyorsa alır ("kedi" aranırken köpek
 * fotoğrafı elensin). Rakip grubu olmayan kavramlar (sahil, kum, deniz gibi birlikte bulunabilenler)
 * birbirini elemez. Sorguda BİRLİKTE istenen kavramlar da birbirine rakip sayılmaz.
 *
 * Model çalıştırmaz: fotoğrafın saklı vektörü ile kayıtlı kavram vektörlerinin iç çarpımıdır.
 * Ölçüm: ml/scripts/bilesik_sorgu_analizi.py.
 */
class CategoryRule(concepts: List<Concept>) {
    private val byId = concepts.associateBy { it.id }
    private val byGroup = concepts.filter { it.rivalGroup.isNotEmpty() }.groupBy { it.rivalGroup }

    fun passes(photoVector: FloatArray, conceptId: Int, queryConcepts: Set<Int>, maxGap: Float): Boolean {
        val c = byId[conceptId] ?: return false
        if (c.rivalGroup.isEmpty()) return true
        val own = ConceptTagger.dot(photoVector, c.vector)
        var rival = Float.NEGATIVE_INFINITY
        for (other in byGroup.getValue(c.rivalGroup)) {
            if (other.id == conceptId || other.id in queryConcepts) continue
            rival = maxOf(rival, ConceptTagger.dot(photoVector, other.vector))
        }
        return rival - own <= (c.rivalGap ?: maxGap)
    }
}
