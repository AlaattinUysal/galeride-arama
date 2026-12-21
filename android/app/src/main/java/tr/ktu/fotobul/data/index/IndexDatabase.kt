package tr.ktu.fotobul.data.index

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/** Telefonda oluşan fotoğraf indeksi (vektörler + Türkçe etiketler) ve kullanıcının kişisel kavramları. */
@Database(
    entities = [
        PhotoEntity::class, PhotoTagEntity::class,
        CustomConceptEntity::class, CustomExampleEntity::class, TagRejectionEntity::class,
    ],
    version = 2,
    exportSchema = true,
    // 1 -> 2: yalnızca yeni tablolar (kişisel kavram, geri bildirim); indeks korunur, yeniden indeksleme gerekmez.
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class IndexDatabase : RoomDatabase() {
    abstract fun dao(): IndexDao
    abstract fun customDao(): CustomConceptDao

    companion object {
        fun create(context: Context): IndexDatabase =
            Room.databaseBuilder(context, IndexDatabase::class.java, "fotobul_indeks.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
