package tr.ktu.fotobul.data.index

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class CustomConceptSummary(
    val id: Long,
    val name: String,
    val groupName: String,
    val positives: Int,
    val negatives: Int,
)

data class RejectedPair(val photoId: Long, val conceptId: Int)

/** Kişisel kavramlar (Yol 2) ve kullanıcı geri bildirimi. Model yok: yalnızca kayıtlar. */
@Dao
interface CustomConceptDao {
    @Query("SELECT * FROM custom_concept ORDER BY createdAt")
    suspend fun concepts(): List<CustomConceptEntity>

    @Query(
        """SELECT c.id, c.name, c.groupName,
           (SELECT COUNT(*) FROM custom_example e WHERE e.conceptId = c.id AND e.positive = 1) AS positives,
           (SELECT COUNT(*) FROM custom_example e WHERE e.conceptId = c.id AND e.positive = 0) AS negatives
           FROM custom_concept c ORDER BY c.groupName, c.name"""
    )
    fun summaries(): Flow<List<CustomConceptSummary>>

    @Query("SELECT * FROM custom_example")
    suspend fun examples(): List<CustomExampleEntity>

    @Query("SELECT * FROM custom_example WHERE conceptId = :conceptId")
    suspend fun examplesOf(conceptId: Long): List<CustomExampleEntity>

    @Query("SELECT * FROM custom_example WHERE positive = 1 AND conceptId IN (:conceptIds)")
    suspend fun positiveExamples(conceptIds: List<Long>): List<CustomExampleEntity>

    @Insert
    suspend fun insertConcept(c: CustomConceptEntity): Long

    @Query("UPDATE custom_concept SET mean = :mean, std = :std, center = :center WHERE id = :id")
    suspend fun updateCalibration(id: Long, mean: Float, std: Float, center: ByteArray)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExamples(e: List<CustomExampleEntity>)

    @Transaction
    suspend fun create(c: CustomConceptEntity, positives: List<Long>): Long {
        val id = insertConcept(c)
        insertExamples(positives.map { CustomExampleEntity(id, it, positive = true) })
        return id
    }

    @Query("DELETE FROM custom_concept WHERE id = :id")
    suspend fun deleteConcept(id: Long)

    @Query("DELETE FROM photo_tag WHERE conceptId = :conceptId")
    suspend fun deleteTagsOfConcept(conceptId: Int)

    @Query("DELETE FROM tag_rejection WHERE conceptId = :conceptId")
    suspend fun deleteRejectionsOfConcept(conceptId: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRejection(r: TagRejectionEntity)

    @Query("SELECT photoId, conceptId FROM tag_rejection WHERE conceptId IN (:conceptIds)")
    suspend fun rejections(conceptIds: List<Int>): List<RejectedPair>

    @Query("SELECT conceptId FROM custom_example WHERE photoId = :photoId AND positive = 1")
    suspend fun conceptsWithExample(photoId: Long): List<Long>

    @Query("SELECT conceptId FROM tag_rejection WHERE photoId = :photoId")
    suspend fun rejectedConceptsOf(photoId: Long): List<Int>
}
