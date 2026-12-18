package tr.ktu.fotobul.data.dictionary

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Türkçe kavram. Vektör bilgisayarda CLIP metin kodlayıcısıyla bir kez hesaplanmıştır;
 * [mean] ve [std], kavramın referans fotoğraf kümesindeki skor dağılımıdır (kalibrasyon).
 * [rivalGroup]: birbirini dışlayan kavramların grubu (ör. kedi/köpek); boşsa kavramın rakibi yoktur.
 * [minZ], [minScore]: kavrama özel eşikler (z ve ham kosinüs skoru), bilgisayarda etiketli veriyle seçilir.
 */
@Entity(tableName = "concept")
data class ConceptEntity(
    @PrimaryKey val id: Int,
    val root: String,
    val category: String,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val vector: ByteArray,
    val mean: Float,
    val std: Float,
    val rivalGroup: String,
    val minZ: Float,
    val minScore: Float,
)

/** Eş anlamlı kelime -> kavram (ör. "tekir" -> kedi). */
@Entity(tableName = "synonym", primaryKeys = ["word", "conceptId"], indices = [Index("word")])
data class SynonymEntity(val word: String, val conceptId: Int)

/** Üst kavram -> kavram (ör. "hayvan" -> kedi, köpek, ...). */
@Entity(tableName = "hypernym", primaryKeys = ["parent", "conceptId"], indices = [Index("parent")])
data class HypernymEntity(val parent: String, val conceptId: Int)

/** Sözlük sürümü, model adı gibi anahtar-değer bilgileri. */
@Entity(tableName = "meta")
data class MetaEntity(@PrimaryKey val key: String, val value: String)
