package tr.ktu.fotobul.indexing

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.ktu.fotobul.FotoBulApp
import tr.ktu.fotobul.data.VectorCodec
import tr.ktu.fotobul.data.index.PhotoEntity
import tr.ktu.fotobul.data.index.PhotoTagEntity
import tr.ktu.fotobul.ml.ImagePreprocessor

/**
 * Galeriyi indeksler: her yeni/değişmiş fotoğraf bir kez görsel kodlayıcıdan geçer, vektörü ve
 * Türkçe etiketleri Room'a yazılır. En yeni fotoğraflar önce işlenir; işlenenler hemen aranabilir.
 */
class IndexWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val container = (context.applicationContext as FotoBulApp).container

    override suspend fun doWork(): Result = withContext(Dispatchers.Default) {
        val dao = container.indexDatabase.dao()
        val dictionary = container.dictionaryRepository.get()
        val gallery = container.galleryRepository.loadPhotos()
        val state = dao.indexState().associateBy { it.id }

        // Açılıştan hemen sonra depolama henüz bağlanmamışsa MediaStore boş döner. Bunu "tüm fotoğraflar
        // silindi" sanıp indeksi temizlememek için boş galeride hiçbir şey yapmadan yeniden denenir.
        if (gallery.isEmpty() && state.isNotEmpty()) {
            Log.w(TAG, "Galeri boş göründü (depolama hazır değil?); indeks korunuyor, daha sonra yeniden denenecek.")
            return@withContext Result.retry()
        }

        // 1) Galeriden silinenleri indeksten çıkar.
        val galleryIds = gallery.mapTo(HashSet()) { it.id }
        state.keys.filter { it !in galleryIds }.chunked(500).forEach { dao.deletePhotos(it) }

        // 2) Sözlük değiştiyse: modeli çalıştırmadan, saklı vektörlerden yeniden etiketle.
        while (true) {
            val old = dao.photosWithOldTags(dictionary.version, 200)
            if (old.isEmpty()) break
            val tags = old.flatMap { dictionary.tagger.tag(it.id, VectorCodec.decode(it.vector)) }
            dao.retag(old.map { it.id }, tags, dictionary.version)
        }

        // 3) Yeni ya da değişmiş fotoğraflar (gallery zaten en yeniden eskiye sıralı).
        val todo = gallery.filter { p -> state[p.id]?.dateModified != p.dateModified }
        if (todo.isEmpty()) return@withContext Result.success(progress(0, 0, 0f, 0))

        setForeground(foregroundInfo(0, todo.size))
        val preprocessor = ImagePreprocessor(applicationContext.contentResolver)
        val photos = ArrayList<PhotoEntity>(BATCH)
        val tags = ArrayList<PhotoTagEntity>(BATCH * 8)
        var done = 0
        var failed = 0
        var totalMs = 0L

        for (p in todo) {
            if (isStopped) break
            val t0 = SystemClock.elapsedRealtime()
            try {
                val vector = container.clipEncoder.encode(preprocessor.load(p.uri))
                val loc = container.galleryRepository.readLocation(p.uri)
                photos += PhotoEntity(
                    id = p.id, uri = p.uri.toString(), takenAt = p.takenAtMillis, dateModified = p.dateModified,
                    latitude = loc?.first, longitude = loc?.second, vector = VectorCodec.encode(vector),
                    indexedAt = System.currentTimeMillis(), dictionaryVersion = dictionary.version,
                )
                tags += dictionary.tagger.tag(p.id, vector)
            } catch (e: Exception) {
                failed++
                Log.w(TAG, "Atlandı: ${p.uri}", e)
            }
            totalMs += SystemClock.elapsedRealtime() - t0
            done++

            if (photos.size >= BATCH || done == todo.size) {
                dao.upsert(photos.toList(), tags.toList())
                photos.clear(); tags.clear()
                val avg = totalMs.toFloat() / done
                setProgress(progress(done, todo.size, avg, failed))
                if (done % (BATCH * 4) == 0 || done == todo.size) setForeground(foregroundInfo(done, todo.size))
            }
        }
        if (photos.isNotEmpty()) dao.upsert(photos, tags)
        val avg = if (done > 0) totalMs.toFloat() / done else 0f
        Log.i(TAG, "İndeksleme bitti: $done fotoğraf, $failed hata, ortalama ${"%.1f".format(avg)} ms/fotoğraf")
        Result.success(progress(done, todo.size, avg, failed))
    }

    private fun progress(done: Int, total: Int, avgMs: Float, failed: Int) = workDataOf(
        KEY_DONE to done, KEY_TOTAL to total, KEY_AVG_MS to avgMs, KEY_FAILED to failed,
    )

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(0, 0)

    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Fotoğraf indeksleme", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("Fotoğraflar indeksleniyor")
            .setContentText(if (total > 0) "$done / $total" else "Hazırlanıyor…")
            .setProgress(total, done, total == 0)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, n)
        }
    }

    companion object {
        const val TAG = "FotoBulIndeks"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_AVG_MS = "avgMs"
        const val KEY_FAILED = "failed"
        private const val BATCH = 16
        private const val CHANNEL = "indeksleme"
        private const val NOTIFICATION_ID = 1001
    }
}
