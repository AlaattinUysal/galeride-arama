package tr.ktu.fotobul.data.index

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/** Telefonda oluşan fotoğraf indeksi (vektörler + Türkçe etiketler). */
@Database(entities = [PhotoEntity::class, PhotoTagEntity::class], version = 1, exportSchema = true)
abstract class IndexDatabase : RoomDatabase() {
    abstract fun dao(): IndexDao

    companion object {
        fun create(context: Context): IndexDatabase =
            Room.databaseBuilder(context, IndexDatabase::class.java, "fotobul_indeks.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
