package tr.ktu.fotobul.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer

/**
 * MobileCLIP2-S0 görsel kodlayıcısı (ONNX Runtime). YALNIZCA indekslemede, fotoğraf başına bir kez çalışır;
 * arama sırasında hiçbir model çalışmaz. Çıktı L2-normalize 512 boyutlu vektördür.
 */
class ClipImageEncoder(private val context: Context) : Closeable {

    private val env = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null

    @Synchronized
    private fun session(): OrtSession = session ?: run {
        val model = copyAssetIfNeeded(MODEL_ASSET)
        val opts = OrtSession.SessionOptions().apply {
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
        }
        env.createSession(model.absolutePath, opts).also { session = it }
    }

    fun encode(chw: FloatArray): FloatArray {
        val s = ImagePreprocessor.SIZE.toLong()
        OnnxTensor.createTensor(env, FloatBuffer.wrap(chw), longArrayOf(1, 3, s, s)).use { input ->
            session().run(mapOf(INPUT to input)).use { result ->
                @Suppress("UNCHECKED_CAST")
                return (result[0].value as Array<FloatArray>)[0]
            }
        }
    }

    /** ONNX Runtime dosya yolundan yüklemeyi sever (45 MB'ı Java belleğine almamak için). */
    private fun copyAssetIfNeeded(name: String): File {
        val target = File(context.noBackupFilesDir, name)
        val size = context.assets.openFd(name).use { it.length }
        if (!target.exists() || target.length() != size) {
            context.assets.open(name).use { src -> target.outputStream().use { src.copyTo(it) } }
        }
        return target
    }

    @Synchronized
    override fun close() {
        session?.close()
        session = null
    }

    companion object {
        const val MODEL_ASSET = "clip_gorsel.onnx"
        private const val INPUT = "goruntu"
    }
}
