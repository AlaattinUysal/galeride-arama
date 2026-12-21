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

/**
 * Yol 2: kullanıcının örnek fotoğraflarla tanımladığı kişisel kavram ("Boncuk", "annemin evi").
 * Kavram vektörü SAKLANMAZ: her yüklemede örnek fotoğrafların saklı vektörlerinden yeniden hesaplanır
 * (model değişip galeri yeniden indekslense bile kavram kaybolmaz). Aramada ve etiketlemede kimliği -[id]'dir.
 * [groupName] boş değilse aynı gruptaki kavramlar kardeştir (ör. "kedilerim": Boncuk, Pamuk, Duman):
 * fotoğraf yalnızca en çok benzediği kardeşe verilir.
 * [mean]/[std]: kavram skorunun galerideki dağılımı (z-kalibrasyonu, sözlük kavramlarındaki gibi).
 * Parametreler benzetimle seçildi: ml/scripts/kisisel_kavram.py.
 */
@Entity(tableName = "custom_concept")
data class CustomConceptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val groupName: String,
    val mean: Float,
    val std: Float,
    /** Kavram tanımlanırken galerinin ortalama vektörü (merkezli yöntem; kalibrasyonla birlikte güncellenir). */
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val center: ByteArray,
    val createdAt: Long,
)

/** Kişisel kavramın örnek fotoğrafı: olumlu (kullanıcının seçtiği) ya da olumsuz ("bu Boncuk değil"). */
@Entity(
    tableName = "custom_example",
    primaryKeys = ["conceptId", "photoId"],
    foreignKeys = [
        ForeignKey(entity = CustomConceptEntity::class, parentColumns = ["id"], childColumns = ["conceptId"],
            onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = PhotoEntity::class, parentColumns = ["id"], childColumns = ["photoId"],
            onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("photoId")],
)
data class CustomExampleEntity(
    val conceptId: Long,
    val photoId: Long,
    val positive: Boolean,
)

/**
 * Kullanıcı geri bildirimi: "bu fotoğraf X değil". Fotoğraf o kavramın sonuçlarından kalıcı olarak çıkar.
 * Sözlük kavramları (pozitif kimlik) ve kişisel kavramlar (negatif kimlik) için ortaktır.
 */
@Entity(
    tableName = "tag_rejection",
    primaryKeys = ["photoId", "conceptId"],
    foreignKeys = [
        ForeignKey(entity = PhotoEntity::class, parentColumns = ["id"], childColumns = ["photoId"],
            onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("conceptId")],
)
data class TagRejectionEntity(
    val photoId: Long,
    val conceptId: Int,
    val createdAt: Long,
)
