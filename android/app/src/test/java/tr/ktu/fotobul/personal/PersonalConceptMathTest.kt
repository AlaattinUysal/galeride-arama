package tr.ktu.fotobul.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.ktu.fotobul.ml.Concept
import tr.ktu.fotobul.ml.ConceptTagger
import kotlin.math.sqrt

class PersonalConceptMathTest {
    private fun norm(v: FloatArray) = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()

    @Test
    fun prototipOrtalamaVeBirimUzunluk() {
        val p = PersonalConceptMath.prototype(listOf(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), emptyList())
        assertEquals(1f, norm(p), 1e-5f)
        assertEquals(p[0], p[1], 1e-6f)
    }

    @Test
    fun olumsuzOrnekVektoruUzaklastirir() {
        val pos = listOf(floatArrayOf(1f, 0.2f))
        val neg = listOf(floatArrayOf(0f, 1f))
        val p0 = PersonalConceptMath.prototype(pos, neg, negativeWeight = 0f)
        val p1 = PersonalConceptMath.prototype(pos, neg, negativeWeight = 0.5f)
        assertTrue(p1[1] < p0[1])
        assertEquals(1f, norm(p1), 1e-5f)
    }

    @Test
    fun merkezliYontemGaleriOrtakBileseniniAtar() {
        // galerideki her fotoğrafta ortak olan 2. bileşen, kavram vektöründen atılır
        val gallery = listOf(floatArrayOf(0f, 1f), floatArrayOf(0.2f, 1f), floatArrayOf(-0.2f, 1f))
        val center = PersonalConceptMath.mean(gallery)
        val p = PersonalConceptMath.prototype(listOf(floatArrayOf(1f, 1f)), emptyList(), center)
        assertEquals(1f, p[0], 1e-5f)
        assertEquals(0f, p[1], 1e-5f)
    }

    @Test
    fun kalibrasyonOrtalamaVeStd() {
        val (m, s) = PersonalConceptMath.calibrate(floatArrayOf(1f, 2f, 3f, 4f))
        assertEquals(2.5f, m, 1e-6f)
        assertEquals(sqrt(1.25f), s, 1e-5f)
        // sabit skorlar: std 0 yerine 1 (sıfıra bölme olmasın)
        assertEquals(1f, PersonalConceptMath.calibrate(floatArrayOf(0.3f, 0.3f)).second, 0f)
    }

    @Test
    fun olumsuzRakipEnAzIkiOrnekleKurulur() {
        val center = floatArrayOf(0f, 0f)
        assertNull(PersonalConceptMath.negativeRival(listOf(floatArrayOf(0f, 1f)), center))
        val r = PersonalConceptMath.negativeRival(listOf(floatArrayOf(0f, 1f), floatArrayOf(0.2f, 1f)), center)!!
        assertEquals(1f, norm(r), 1e-5f)
    }

    @Test
    fun olumsuzRakibeDahaYakinFotografElenir() {
        val proto = floatArrayOf(1f, 0f)
        val rival = floatArrayOf(0f, 1f)
        val kavramaYakin = floatArrayOf(0.9f, 0.3f)
        val rakibeYakin = floatArrayOf(0.5f, 0.8f)
        assertTrue(PersonalConceptMath.beatsNegative(kavramaYakin, ConceptTagger.dot(kavramaYakin, proto), rival))
        assertFalse(PersonalConceptMath.beatsNegative(rakibeYakin, ConceptTagger.dot(rakibeYakin, proto), rival))
        assertTrue(PersonalConceptMath.beatsNegative(rakibeYakin, 0f, null))
    }

    @Test
    fun etiketleyiciOlumsuzRakibiUygular() {
        fun concept(neg: FloatArray?) = Concept(id = -1, root = "Karabas", category = "kişisel",
            vector = floatArrayOf(1f, 0f), mean = 0f, std = 0.1f, rivalGroup = "", minZ = 3f, minScore = -1f,
            negativeVector = neg)
        val foto = floatArrayOf(0.5f, 0.8f)  // z = 5 (eşiği geçer) ama rakibe daha yakın
        assertEquals(1, ConceptTagger(listOf(concept(null))).tag(7, foto).size)
        assertEquals(0, ConceptTagger(listOf(concept(floatArrayOf(0f, 1f)))).tag(7, foto).size)
    }
}
