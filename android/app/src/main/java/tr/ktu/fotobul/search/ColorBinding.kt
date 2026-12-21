package tr.ktu.fotobul.search

import tr.ktu.fotobul.ml.Concept
import tr.ktu.fotobul.ml.ConceptTagger

/**
 * Renk + nesne bağlama ("kırmızı araba", "beyaz köpek").
 *
 * Etiket tabanlı dizinde "kırmızı" ve "araba" ayrı etiketlerdir; kırmızı tişörtlü biri ile beyaz bir
 * araba olan fotoğraf da ikisini birden taşır. Bu yüzden renk teriminin hemen ardından bir terim
 * geliyorsa renk ona bağlanır: renk terimi yalnızca fotoğrafta o terim bulunduğunda VE istenen renk
 * fotoğrafın en baskın rengi olduğunda (diğer renk kavramlarından en fazla [gap] geride) sağlanır.
 * Sağlanmazsa fotoğraf "kısmen eşleşenler" bölümüne düşer.
 *
 * Model çalışmaz: saklı fotoğraf vektörü ile renk kavramlarının vektörleri arasında iç çarpım.
 * Bilgisayardaki karşılaştırma (renk+nesne vektörleri, bağlamasız eşik, baskın renk): ml/sonuclar/renk_baglama.txt
 */
class ColorBinding(
    concepts: List<Concept>,
    private val gap: Float,
    private val useZ: Boolean,
    /** Ölçümde bağlamasız eşik daha iyi çıkarsa sözlük bağlamayı kapatır (meta renk_olcut = "yok"). */
    private val enabled: Boolean = true,
) {

    private val colors = concepts.filter { it.category == CATEGORY }
    val colorIds: Set<Int> = colors.mapTo(HashSet()) { it.id }

    /** Bu terim yalnızca renk kavramlarından mı oluşuyor ("kırmızı", "lacivert" -> mavi)? */
    fun isColorTerm(conceptIds: Set<Int>) = enabled && conceptIds.isNotEmpty() && conceptIds.all { it in colorIds }

    /** [colorId], fotoğrafın en baskın rengi mi (en iyi diğer renkten en fazla [gap] geride)? */
    fun isDominant(photo: FloatArray, colorId: Int): Boolean {
        var own = Float.NaN
        var best = Float.NEGATIVE_INFINITY
        for (c in colors) {
            val raw = ConceptTagger.dot(photo, c.vector)
            val s = if (useZ) (raw - c.mean) / c.std else raw
            if (c.id == colorId) own = s else best = maxOf(best, s)
        }
        return !own.isNaN() && best - own <= gap
    }

    companion object {
        const val CATEGORY = "renk"
    }
}
