package tr.ktu.fotobul.data.gallery

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Cihaz galerisindeki fotoğrafları MediaStore üzerinden okur. */
class GalleryRepository(private val context: Context) {

    private val collection =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

    /** Tüm fotoğrafları en yeniden en eskiye doğru döndürür. */
    suspend fun loadPhotos(): List<GalleryPhoto> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
        )
        val sortOrder =
            "${MediaStore.Images.Media.DATE_TAKEN} DESC, ${MediaStore.Images.Media.DATE_ADDED} DESC"

        val photos = mutableListOf<GalleryPhoto>()
        context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val modifiedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val widthCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val taken = c.getLong(takenCol)
                val takenAt = if (taken > 0) taken else c.getLong(addedCol) * 1000L
                photos += GalleryPhoto(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    displayName = c.getString(nameCol) ?: "",
                    takenAtMillis = takenAt,
                    dateModified = c.getLong(modifiedCol),
                    width = c.getInt(widthCol),
                    height = c.getInt(heightCol),
                )
            }
        }
        photos
    }

    /**
     * EXIF içindeki GPS konumu (enlem, boylam). Android 10+ konumu ancak ACCESS_MEDIA_LOCATION izniyle
     * ve "orijinal" URI üzerinden verir; izin yoksa ya da konum yoksa null döner.
     */
    fun readLocation(uri: Uri): Pair<Double, Double>? = runCatching {
        val original = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.setRequireOriginal(uri) else uri
        context.contentResolver.openInputStream(original)?.use { s ->
            androidx.exifinterface.media.ExifInterface(s).latLong?.let { it[0] to it[1] }
        }
    }.getOrNull()
}
