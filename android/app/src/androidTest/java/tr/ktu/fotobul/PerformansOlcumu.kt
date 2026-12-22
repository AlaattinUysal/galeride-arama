package tr.ktu.fotobul

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tr.ktu.fotobul.ml.ImagePreprocessor
import java.io.File
import java.nio.LongBuffer

/**
 * Rapor 1.1.3: cihazda süre ölçümü. SALT OKUNUR: indekse ve kişisel kavramlara yazmaz.
 * DİKKAT: `connectedAndroidTest` ile çalıştırma; test sonunda uygulamayı (ve indeksi) kaldırır.
 * `adb install -r` + `am instrument` kullan (bkz. README).
 */
@RunWith(AndroidJUnit4::class)
class PerformansOlcumu {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FotoBulApp
    private val c get() = app.container

    private fun ms(t0: Long) = (System.nanoTime() - t0) / 1e6

    private fun yaz(ad: String, xs: List<Double>) {
        val s = xs.sorted()
        fun q(p: Double) = s[((s.size - 1) * p).toInt()]
        Log.i(TAG, "%s | n=%d ortalama=%.2f ortanca=%.2f p95=%.2f enaz=%.2f encok=%.2f ms"
            .format(java.util.Locale.ROOT, ad, s.size, s.average(), q(.5), q(.95), s.first(), s.last()))
    }

    @Test fun indeksleme() = runBlocking {
        Log.i(TAG, "Cihaz: ${Build.MODEL}, API ${Build.VERSION.SDK_INT}, ${Build.SUPPORTED_ABIS[0]}, " +
            "${Runtime.getRuntime().availableProcessors()} çekirdek")
        val hepsi = c.galleryRepository.loadPhotos()
        assertTrue("Galeri boş", hepsi.size > ISINMA)
        val adim = maxOf(1, hepsi.size / (FOTO + ISINMA))
        val fotolar = hepsi.filterIndexed { i, _ -> i % adim == 0 }.take(FOTO + ISINMA)
        val tagger = c.dictionaryRepository.get().tagger
        val on = ImagePreprocessor(app.contentResolver)
        val a = ArrayList<Double>(); val b = ArrayList<Double>(); val d = ArrayList<Double>(); val t = ArrayList<Double>()
        fotolar.forEachIndexed { i, p ->
            val t0 = System.nanoTime(); val x = on.load(p.uri); val m0 = ms(t0)
            val t1 = System.nanoTime(); val v = c.clipEncoder.encode(x); val m1 = ms(t1)
            val t2 = System.nanoTime(); tagger.tag(p.id, v); val m2 = ms(t2)
            if (i >= ISINMA) { a += m0; b += m1; d += m2; t += m0 + m1 + m2 }
        }
        yaz("indeksleme/ön işleme", a); yaz("indeksleme/görsel model", b)
        yaz("indeksleme/etiketleme", d); yaz("indeksleme/toplam", t)
    }

    @Test fun arama() = runBlocking {
        repeat(3) { SORGULAR.forEach { c.searchRepository.search(it) } }
        val hepsi = ArrayList<Double>()
        for (q in SORGULAR) {
            var n = 0
            val xs = List(TEKRAR) {
                val t0 = System.nanoTime(); val r = c.searchRepository.search(q); n = r.results.size; ms(t0)
            }
            yaz("arama/$q ($n sonuç)", xs); hepsi += xs
        }
        yaz("arama/TÜMÜ", hepsi)
    }

    /** Klasik yöntem: her aramada metin kodlayıcı. Model dosyası ölçüm için geçici olarak kopyalanır. */
    @Test fun klasikMetinKodlayici() {
        val f = File(app.cacheDir, "clip_metin.onnx")
        if (!f.exists()) { Log.i(TAG, "metin kodlayıcı dosyası yok, atlandı"); return }
        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
        }
        val t0 = System.nanoTime()
        env.createSession(f.absolutePath, opts).use { s ->
            Log.i(TAG, "klasik/model yükleme %.0f ms".format(java.util.Locale.ROOT, ms(t0)))
            // "a dog in the snow" (süre jetonların içeriğinden bağımsızdır: girdi hep 77 uzunlukta).
            val jeton = LongArray(77).also { longArrayOf(49406, 320, 1929, 530, 518, 2583, 49407).copyInto(it) }
            val xs = List(ISINMA + TEKRAR * 5) {
                val t1 = System.nanoTime()
                OnnxTensor.createTensor(env, LongBuffer.wrap(jeton), longArrayOf(1, 77)).use { x ->
                    s.run(mapOf("jeton" to x)).use { r -> r[0].value }
                }
                ms(t1)
            }
            yaz("klasik/metin kodlayıcı (çeviri hariç)", xs.drop(ISINMA))
        }
    }

    private companion object {
        const val TAG = "FotoBulOlcum"
        const val FOTO = 100
        const val ISINMA = 10
        const val TEKRAR = 20
        val SORGULAR = listOf("köpek", "karda köpek", "sahilde gün batımı", "bisikletli çocuk", "piknik", "siyah köpek",
            "kayak", "dağ", "parkta çocuk", "havuzda çocuk", "kırmızı araba", "yaşlı kadın", "geçen yaz sahil",
            "karda kedi ve bisiklet", "çimde koşan köpek")
    }
}
