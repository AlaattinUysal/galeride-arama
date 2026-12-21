package tr.ktu.fotobul.data.index

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class PhotoIndexState(val id: Long, val dateModified: Long, val dictionaryVersion: Int)

data class TagHit(val photoId: Long, val conceptId: Int, val score: Float, val z: Float)

data class PhotoRef(val id: Long, val uri: String, val takenAt: Long)

@Dao
interface IndexDao {
    @Query("SELECT id, dateModified, dictionaryVersion FROM photo")
    suspend fun indexState(): List<PhotoIndexState>

    @Query("SELECT COUNT(*) FROM photo")
    fun photoCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhotos(photos: List<PhotoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTags(tags: List<PhotoTagEntity>)

    @Query("DELETE FROM photo_tag WHERE photoId IN (:ids)")
    suspend fun deleteTagsOf(ids: List<Long>)

    @Query("DELETE FROM photo WHERE id IN (:ids)")
    suspend fun deletePhotos(ids: List<Long>)

    @Transaction
    suspend fun upsert(photos: List<PhotoEntity>, tags: List<PhotoTagEntity>) {
        deleteTagsOf(photos.map { it.id })
        insertPhotos(photos)
        insertTags(tags)
    }

    @Query("SELECT id, vector FROM photo WHERE dictionaryVersion != :version LIMIT :limit")
    suspend fun photosWithOldTags(version: Int, limit: Int): List<PhotoVector>

    @Query("UPDATE photo SET dictionaryVersion = :version WHERE id IN (:ids)")
    suspend fun markRetagged(ids: List<Long>, version: Int)

    @Transaction
    suspend fun retag(ids: List<Long>, tags: List<PhotoTagEntity>, version: Int) {
        deleteTagsOf(ids)
        insertTags(tags)
        markRetagged(ids, version)
    }

    /** Arama: verilen kavramlardan birine eşik üstü bağlı fotoğraflar. Model yok, yalnızca SQL. */
    @Query(
        "SELECT photoId, conceptId, score, z FROM photo_tag WHERE conceptId IN (:conceptIds) AND z >= :minZ"
    )
    suspend fun tagHits(conceptIds: List<Int>, minZ: Float): List<TagHit>

    /** Tüm galerinin saklı vektörleri, sayfa sayfa (kişisel kavram kalibrasyonu için; model yok). */
    @Query("SELECT id, vector FROM photo ORDER BY id LIMIT :limit OFFSET :offset")
    suspend fun vectorPage(limit: Int, offset: Int): List<PhotoVector>

    @Query("SELECT id, vector FROM photo WHERE id IN (:ids)")
    suspend fun photoVectors(ids: List<Long>): List<PhotoVector>

    @Query("SELECT id, uri, takenAt FROM photo WHERE id IN (:ids)")
    suspend fun photoRefs(ids: List<Long>): List<PhotoRef>

    @Query("SELECT id, uri, takenAt FROM photo WHERE takenAt BETWEEN :from AND :to ORDER BY takenAt DESC")
    suspend fun photosBetween(from: Long, to: Long): List<PhotoRef>

    @Query("SELECT id, uri, takenAt FROM photo ORDER BY takenAt DESC")
    suspend fun allPhotoRefs(): List<PhotoRef>

    @Query("SELECT * FROM photo_tag WHERE photoId = :photoId ORDER BY z DESC")
    suspend fun tagsOf(photoId: Long): List<PhotoTagEntity>

    @Query("SELECT uri FROM photo WHERE id = :photoId")
    suspend fun uriOf(photoId: Long): String?
}

data class PhotoVector(val id: Long, val vector: ByteArray)
