package tr.ktu.fotobul.data.index

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** İndekslenmiş fotoğraf. [id] MediaStore kimliğidir. */
@Entity(tableName = "photo", indices = [Index("takenAt")])
data class PhotoEntity(
    @PrimaryKey val id: Long,
    val uri: String,
    val takenAt: Long,
    val dateModified: Long,
    val latitude: Double?,
    val longitude: Double?,
    /** CLIP görsel vektörü. Sözlük değişince model yeniden çalıştırılmadan etiketler bundan yeniden hesaplanır. */
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val vector: ByteArray,
    val indexedAt: Long,
    /** Etiketlerin hangi sözlük sürümüyle üretildiği. */
    val dictionaryVersion: Int,
)

/**
 * Asıl arama indeksi: fotoğraf -> Türkçe kavram.
 * [score] ham kosinüs benzerliği, [z] kavram bazında kalibre edilmiş skor,
 * [categoryGap] aynı kategorideki en iyi kavramın skoruyla fark (0 = kategorisinin en iyisi).
 */
@Entity(
    tableName = "photo_tag",
    primaryKeys = ["photoId", "conceptId"],
    foreignKeys = [
        ForeignKey(
            entity = PhotoEntity::class,
            parentColumns = ["id"],
            childColumns = ["photoId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conceptId"), Index("photoId")],
)
data class PhotoTagEntity(
    val photoId: Long,
    val conceptId: Int,
    val score: Float,
    val z: Float,
    val categoryGap: Float,
)
