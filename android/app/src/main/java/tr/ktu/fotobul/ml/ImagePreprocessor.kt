package tr.ktu.fotobul.ml

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * CLIP görsel kodlayıcısının beklediği girdiyi hazırlar; Python tarafındaki ml/scripts/ortak.py ile aynı:
 * EXIF yönü uygulanır, kısa kenar [SIZE]'a ölçeklenir, ortadan SIZE x SIZE kırpılır, [0,1] aralığında
 * CHW float dizisine çevrilir (MobileCLIP2: ortalama 0, std 1 -> ek normalizasyon yok).
 */
class ImagePreprocessor(private val resolver: ContentResolver) {

    fun load(uri: Uri): FloatArray {
        val scaled = decodeScaled(uri)
        val cropped = centerCrop(scaled)
        if (cropped !== scaled) scaled.recycle()
        return toChw(cropped).also { cropped.recycle() }
    }

    private fun targetSize(w: Int, h: Int): Pair<Int, Int> {
        val s = SIZE.toFloat() / min(w, h)
        return max(SIZE, (w * s).roundToInt()) to max(SIZE, (h * s).roundToInt())
    }

    private fun decodeScaled(uri: Uri): Bitmap =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder EXIF yönünü kendisi uygular ve doğrudan hedef boyutta çözer (bellek dostu).
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val (tw, th) = targetSize(info.size.width, info.size.height)
                decoder.setTargetSize(tw, th)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            decodeLegacy(uri)
        }

    private fun decodeLegacy(uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, opts) }
            ?: error("Görüntü çözülemedi: $uri")
        val degrees = resolver.openInputStream(uri).use { s ->
            s?.let { ExifInterface(it).rotationDegrees } ?: 0
        }
        val (tw, th) = if (degrees % 180 == 0) targetSize(raw.width, raw.height) else targetSize(raw.height, raw.width)
        val m = Matrix().apply {
            postRotate(degrees.toFloat())
        }
        val rotated = if (degrees != 0) Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true) else raw
        if (rotated !== raw) raw.recycle()
        return Bitmap.createScaledBitmap(rotated, tw, th, true).also { if (it !== rotated) rotated.recycle() }
    }

    private fun centerCrop(b: Bitmap): Bitmap {
        if (b.width == SIZE && b.height == SIZE) return b
        val left = (b.width - SIZE) / 2
        val top = (b.height - SIZE) / 2
        return Bitmap.createBitmap(b, left, top, SIZE, SIZE)
    }

    private fun toChw(b: Bitmap): FloatArray {
        val px = IntArray(SIZE * SIZE)
        b.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
        val plane = SIZE * SIZE
        val out = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val c = px[i]
            out[i] = ((c shr 16) and 0xFF) / 255f
            out[plane + i] = ((c shr 8) and 0xFF) / 255f
            out[2 * plane + i] = (c and 0xFF) / 255f
        }
        return out
    }

    companion object {
        const val SIZE = 256
    }
}
