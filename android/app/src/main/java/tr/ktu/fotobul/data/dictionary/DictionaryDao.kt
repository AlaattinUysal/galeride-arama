package tr.ktu.fotobul.data.dictionary

import androidx.room.Dao
import androidx.room.Query

@Dao
interface DictionaryDao {
    @Query("SELECT * FROM concept ORDER BY id")
    suspend fun concepts(): List<ConceptEntity>

    @Query("SELECT * FROM synonym")
    suspend fun synonyms(): List<SynonymEntity>

    @Query("SELECT * FROM hypernym")
    suspend fun hypernyms(): List<HypernymEntity>

    @Query("SELECT value FROM meta WHERE `key` = :key")
    suspend fun meta(key: String): String?
}
