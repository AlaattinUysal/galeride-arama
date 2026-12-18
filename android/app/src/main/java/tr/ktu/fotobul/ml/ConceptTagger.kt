package tr.ktu.fotobul.ml

import tr.ktu.fotobul.data.index.PhotoTagEntity

/** Bellekteki kavram (sözlükten). */
class Concept(
    val id: Int,
    val root: String,
    val category: String,
    val vector: FloatArray,
    val mean: Float,
    val std: Float,
    val rivalGroup: String,
    val minZ: Float,
    val minScore: Float,
) {
    /** Fotoğraf bu kavram için tek başına yeterince güçlü mü (rakip karşılaştırması hariç)? */
    fun accepts(score: Float, z: Float) = z >= minZ && score >= minScore
}

/**
 * Fotoğraf vektöründen Türkçe etiketler üretir. Model çalıştırmaz: yalnızca kayıtlı kavram
 * vektörleriyle iç çarpım (kosinüs benzerliği) ve kalibrasyon.
 *
 * - z = (skor - kavramın ortalaması) / kavramın std'si : kavram bazında kalibrasyon
 * - categoryGap = rakip grubundaki en iyi skor - skor : "kedi" etiketi, aynı fotoğrafta "köpek" çok daha
 *   yüksekse elenebilsin diye saklanır. Rakip grubu olmayan kavramda 0'dır.
 * Eşikler aramada uygulanır; indekste geniş tutulur ki eşik değişince yeniden indeksleme gerekmesin.
 */
class ConceptTagger(private val concepts: List<Concept>) {

    fun tag(photoId: Long, v: FloatArray): List<PhotoTagEntity> {
        val scores = FloatArray(concepts.size) { i -> dot(v, concepts[i].vector) }
        val groupBest = HashMap<String, Float>()
        concepts.forEachIndexed { i, c ->
            if (c.rivalGroup.isNotEmpty())
                groupBest[c.rivalGroup] = maxOf(groupBest[c.rivalGroup] ?: Float.NEGATIVE_INFINITY, scores[i])
        }
        return concepts.indices.mapNotNull { i ->
            val c = concepts[i]
            val z = (scores[i] - c.mean) / c.std
            if (z < c.minZ - STORE_MARGIN_Z) null
            else {
                val gap = if (c.rivalGroup.isEmpty()) 0f else groupBest.getValue(c.rivalGroup) - scores[i]
                PhotoTagEntity(photoId, c.id, scores[i], z, gap)
            }
        }
    }

    companion object {
        /**
         * Etiket, kavramın arama eşiğinin bu kadar altına kadar indekse yazılır: eşikler sözlük
         * güncellemesiyle biraz değişse de yeniden indeksleme gerekmesin.
         */
        const val STORE_MARGIN_Z = 1.0f

        fun dot(a: FloatArray, b: FloatArray): Float {
            var s = 0f
            for (i in a.indices) s += a[i] * b[i]
            return s
        }
    }
}
