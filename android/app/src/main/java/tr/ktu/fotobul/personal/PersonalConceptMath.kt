package tr.ktu.fotobul.personal

import kotlin.math.sqrt

/**
 * Yol 2'nin hesap çekirdeği: örnek fotoğrafların SAKLI vektörlerinden kavram vektörü ve kalibrasyon.
 * Hiçbir model çalışmaz; yalnızca ortalama, fark ve iç çarpım. Parametreler bilgisayarda benzetimle seçildi
 * (ml/scripts/kisisel_kavram.py, sonuclar/kisisel_kavram.txt).
 */
object PersonalConceptMath {
    /**
     * Kavramın galeri içi z eşiği. Benzetimde (Places365, F0.5) ve emülatör galerisinde ölçüldü: z >= 3.0'te
     * kesinlik ~%80, z >= 2.5'te ~%70 (kesinlik öncelikli seçildi).
     */
    const val MIN_Z = 3.0f

    /**
     * Onay turlarında "Bunlar da X mi?" diye sorulabilecek fotoğrafların alt sınırı. Sorulanlar kavrama otomatik
     * girmez: kullanıcı "evet" derse örnek, "hayır" derse olumsuz örnek olur.
     */
    const val SUGGEST_Z = 2.0f

    /**
     * Bir onay turunda sorulan fotoğraf sayısı (henüz sorulmamış, z >= [SUGGEST_Z] olan en benzerler).
     * Benzetimde (ml/scripts/kisisel_kavram_onay.py) 3 örnekle başlayıp 1 tur sonra kullanıcının gördüğü sonuçlarda
     * kesinlik 0.56 -> 0.85, 3 tur sonra 0.998 (duyarlılık 0.28 -> 0.66); emülatör galerisinde 1 turda 0.90 -> 1.00.
     */
    const val QUESTIONS_PER_ROUND = 8

    /**
     * "Olumsuz rakip" için gereken en az olumsuz örnek. Olumsuz örneklerin merkezli ortalaması bir rakip kavram gibi
     * kullanılır: fotoğraf kavrama ancak kavram vektörüne bu rakipten daha yakınsa girer. Benzetimde sonradan eklenen
     * fotoğraflarda doğruyu artırıp yanlışı azalttı (Places: 2.19/1.71 -> 2.48/1.18 doğru/yanlış).
     */
    const val MIN_NEGATIVES_FOR_RIVAL = 2

    /** Kardeş kavramlardan en az bu kadar daha benzer olmalı (ham kosinüs). */
    const val SIBLING_MARGIN = 0.03f

    /**
     * "Bu X değil" örneklerinin kavram vektörüne etkisi: v -= b * ort(olumsuz) (Rocchio). Benzetimde sonradan
     * eklenen fotoğraflarda kazanç ölçülmedi (seçilen b = 0); olumsuz örnek yalnızca o fotoğrafı sonuçtan çıkarır.
     */
    const val NEGATIVE_WEIGHT = 0.0f

    /** Kavram tanımlamak için gereken en az örnek fotoğraf. */
    const val MIN_EXAMPLES = 3

    /**
     * Kavram vektörü ("merkezli" yöntem): olumlu örneklerin ortalaması - galerinin ortalaması [center], birim uzunlukta.
     * Galeri ortalamasını çıkarmak, galerideki her fotoğrafta ortak olan bileşeni (aynı telefon, benzer ortamlar)
     * atar; benzetimde düz ortalamaya göre yanlışları azalttı.
     */
    fun prototype(
        positives: List<FloatArray>,
        negatives: List<FloatArray>,
        center: FloatArray? = null,
        negativeWeight: Float = NEGATIVE_WEIGHT,
    ): FloatArray {
        require(positives.isNotEmpty()) { "En az bir olumlu örnek gerekir" }
        val d = positives.first().size
        val p = FloatArray(d)
        for (v in positives) for (i in 0 until d) p[i] += v[i] / positives.size
        if (center != null) for (i in 0 until d) p[i] -= center[i]
        if (negatives.isNotEmpty() && negativeWeight > 0f) {
            for (v in negatives) for (i in 0 until d) p[i] -= negativeWeight * v[i] / negatives.size
        }
        var n = 0f
        for (x in p) n += x * x
        n = sqrt(n)
        if (n > 0f) for (i in 0 until d) p[i] /= n
        return p
    }

    /**
     * Olumsuz rakip vektörü: ort(olumsuz) - [center], birim uzunlukta. [MIN_NEGATIVES_FOR_RIVAL]'dan az olumsuz
     * örnek varsa null (tek bir "hayır" kavramı fazla daraltmasın).
     */
    fun negativeRival(negatives: List<FloatArray>, center: FloatArray): FloatArray? =
        if (negatives.size < MIN_NEGATIVES_FOR_RIVAL) null
        else prototype(negatives, emptyList(), center, negativeWeight = 0f)

    /** Fotoğraf olumsuz rakibe kavramdan daha yakın değilse geçer. */
    fun beatsNegative(v: FloatArray, score: Float, rival: FloatArray?): Boolean {
        if (rival == null) return true
        var r = 0f
        for (i in v.indices) r += v[i] * rival[i]
        return score >= r
    }

    /** Galerideki tüm fotoğraf vektörlerinin ortalaması. */
    fun mean(vectors: Collection<FloatArray>): FloatArray {
        val d = vectors.firstOrNull()?.size ?: return FloatArray(0)
        val m = FloatArray(d)
        for (v in vectors) for (i in 0 until d) m[i] += v[i] / vectors.size
        return m
    }

    /** Kavram skorunun galerideki ortalaması ve standart sapması (z-kalibrasyonu). */
    fun calibrate(scores: FloatArray): Pair<Float, Float> {
        if (scores.isEmpty()) return 0f to 1f
        val mean = scores.average().toFloat()
        var v = 0.0
        for (s in scores) v += (s - mean).toDouble() * (s - mean)
        val std = sqrt(v / scores.size).toFloat()
        return mean to if (std > 1e-6f) std else 1f
    }
}
