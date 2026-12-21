package tr.ktu.fotobul

import android.content.Context
import tr.ktu.fotobul.data.dictionary.DictionaryDatabase
import tr.ktu.fotobul.data.dictionary.DictionaryRepository
import tr.ktu.fotobul.data.gallery.GalleryRepository
import tr.ktu.fotobul.data.index.IndexDatabase
import tr.ktu.fotobul.indexing.IndexingManager
import tr.ktu.fotobul.ml.ClipImageEncoder
import tr.ktu.fotobul.personal.PersonalConceptRepository
import tr.ktu.fotobul.search.SearchRepository

/**
 * Basit bağımlılık kapsayıcısı (Hilt yerine). Bileşenler burada bir kez oluşturulur
 * ve ViewModel fabrikalarına buradan verilir.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val galleryRepository: GalleryRepository by lazy { GalleryRepository(appContext) }
    val dictionaryDatabase: DictionaryDatabase by lazy { DictionaryDatabase.create(appContext) }
    val indexDatabase: IndexDatabase by lazy { IndexDatabase.create(appContext) }
    val dictionaryRepository: DictionaryRepository by lazy { DictionaryRepository(dictionaryDatabase, indexDatabase) }
    val clipEncoder: ClipImageEncoder by lazy { ClipImageEncoder(appContext) }
    val indexingManager: IndexingManager by lazy { IndexingManager(appContext) }
    val searchRepository: SearchRepository by lazy {
        SearchRepository(indexDatabase.dao(), indexDatabase.customDao(), dictionaryRepository)
    }
    val personalConcepts: PersonalConceptRepository by lazy {
        PersonalConceptRepository(indexDatabase, dictionaryRepository)
    }
}
