package tr.ktu.fotobul.data.gallery

import android.net.Uri

/** MediaStore'dan okunan bir galeri fotoğrafı. */
data class GalleryPhoto(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    /** Çekim zamanı (epoch ms). Yoksa galeriye eklenme zamanı kullanılır. */
    val takenAtMillis: Long,
    /** Son değişiklik zamanı (epoch sn). Fotoğraf düzenlenirse yeniden indekslenir. */
    val dateModified: Long,
    val width: Int,
    val height: Int,
)
