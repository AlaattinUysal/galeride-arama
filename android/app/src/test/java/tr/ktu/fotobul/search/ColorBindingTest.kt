package tr.ktu.fotobul.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.ktu.fotobul.ml.Concept

class ColorBindingTest {
    private fun c(id: Int, cat: String, vararg v: Float) =
        Concept(id, "k$id", cat, floatArrayOf(*v), mean = 0f, std = 1f, rivalGroup = "", minZ = 0f, minScore = 0f)

    // 1: kırmızı, 2: beyaz, 3: mavi (renk); 9: araba (renk değil, baskınlığa katılmaz)
    private val concepts = listOf(
        c(1, "renk", 1f, 0f, 0f), c(2, "renk", 0f, 1f, 0f), c(3, "renk", 0f, 0f, 1f), c(9, "ulasim", 1f, 1f, 1f),
    )
    private val b = ColorBinding(concepts, gap = 0f, useZ = false)

    @Test fun renkTerimi() {
        assertTrue(b.isColorTerm(setOf(1)))
        assertFalse(b.isColorTerm(setOf(9)))
        assertFalse(b.isColorTerm(setOf(1, 9)))
        assertFalse(b.isColorTerm(emptySet()))
    }

    @Test fun baskinRenkKazanir() {
        val kirmiziAgir = floatArrayOf(0.8f, 0.5f, 0.1f)
        assertTrue(b.isDominant(kirmiziAgir, 1))
        assertFalse(b.isDominant(kirmiziAgir, 2))   // beyaz araba sorgusu: bu fotoğraf kısmiye düşer
    }

    @Test fun farkPayiIkinciRengiKabulEder() {
        val v = floatArrayOf(0.60f, 0.58f, 0.1f)
        assertFalse(b.isDominant(v, 2))
        assertTrue(ColorBinding(concepts, gap = 0.05f, useZ = false).isDominant(v, 2))
    }
}
