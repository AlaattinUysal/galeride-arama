package tr.ktu.fotobul.data.dictionary

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Salt okunur Türkçe kavram sözlüğü. `assets/sozluk.db` dosyasından kopyalanır
 * (bkz. ml/scripts/sozluk_db_olustur.py). Sözlük güncellenince [VERSION] artırılır ve
 * Room dosyayı assets'ten yeniden kopyalar; kullanıcının indeks veritabanı etkilenmez.
 */
@Database(
    entities = [ConceptEntity::class, SynonymEntity::class, HypernymEntity::class, MetaEntity::class],
    version = DictionaryDatabase.VERSION,
    exportSchema = true,
)
abstract class DictionaryDatabase : RoomDatabase() {
    abstract fun dao(): DictionaryDao

    companion object {
        const val VERSION = 3
        const val ASSET = "sozluk.db"

        fun create(context: Context): DictionaryDatabase =
            Room.databaseBuilder(context, DictionaryDatabase::class.java, "sozluk.db")
                .createFromAsset(ASSET)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
