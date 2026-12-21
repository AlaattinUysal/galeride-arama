package tr.ktu.fotobul.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tr.ktu.fotobul.AppContainer
import tr.ktu.fotobul.FotoBulApp
import tr.ktu.fotobul.data.gallery.MediaAccess
import tr.ktu.fotobul.indexing.IndexProgress
import tr.ktu.fotobul.search.SearchOutcome
import tr.ktu.fotobul.ui.common.GridPhoto

data class SearchUiState(
    val access: MediaAccess = MediaAccess.NONE,
    val gallery: List<GridPhoto> = emptyList(),
    val galleryLoaded: Boolean = false,
    val query: String = "",
    val suggestions: List<String> = emptyList(),
    val outcome: SearchOutcome? = null,
    val indexedCount: Int = 0,
    val indexedIds: Set<Long> = emptySet(),
    val dictionaryCount: Int = 0,
    val progress: IndexProgress = IndexProgress(false, 0, 0, 0f, 0),
    val error: String? = null,
)

@OptIn(FlowPreview::class)
class SearchViewModel(private val c: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()
    private val query = MutableStateFlow("")

    init {
        c.indexingManager.progress.onEach { p -> _state.update { it.copy(progress = p) } }.launchIn(viewModelScope)

        // Galeri rozetleri sorgu metninden bağımsızdır. Yalnızca fotoğraf tablosu değişince yenile.
        c.indexDatabase.dao().photoCount().conflate().onEach {
            val ids = c.indexDatabase.dao().indexState().mapTo(HashSet()) { it.id }
            _state.update { it.copy(indexedIds = ids) }
        }.launchIn(viewModelScope)

        // Sorgu değişince ya da indeks büyüdükçe (indeksleme sürerken) aramayı yenile. Model yok: hızlı.
        combine(query.debounce(200), c.indexDatabase.dao().photoCount()) { q, n -> q to n }
            .distinctUntilChanged()
            .onEach { (q, n) ->
                _state.update { it.copy(indexedCount = n) }
                runSearch(q)
            }
            .launchIn(viewModelScope)
    }

    fun onAccessChanged(access: MediaAccess) {
        val changed = access != _state.value.access
        _state.update { it.copy(access = access) }
        if (access == MediaAccess.NONE) return
        if (changed || _state.value.gallery.isEmpty()) {
            viewModelScope.launch {
                runCatching { c.galleryRepository.loadPhotos() }
                    .onSuccess { list -> _state.update { s -> s.copy(gallery = list.map { GridPhoto(it.id, it.uri) }, galleryLoaded = true) } }
                    .onFailure { e -> _state.update { it.copy(error = e.message) } }
            }
        }
        c.indexingManager.start()
        // Kişisel kavram eklenip/silinip dönüldüyse ya da geri bildirim verildiyse sonuçlar yenilensin.
        viewModelScope.launch { runSearch(query.value) }
    }

    fun reindex() = c.indexingManager.start()

    fun onQueryChange(q: String) {
        _state.update { it.copy(query = q) }
        query.value = q
        viewModelScope.launch {
            val last = if (q.endsWith(" ")) "" else q.substringAfterLast(' ')
            val s = if (last.length >= 2) c.searchRepository.suggest(last) else emptyList()
            _state.update { it.copy(suggestions = s) }
        }
    }

    fun applySuggestion(s: String) {
        val q = _state.value.query
        val head = if (q.contains(' ')) q.substringBeforeLast(' ') + " " else ""
        onQueryChange("$head$s ")
    }

    private suspend fun runSearch(q: String) {
        if (q.isBlank()) {
            _state.update { it.copy(outcome = null) }
            return
        }
        runCatching { c.searchRepository.search(q) }
            .onSuccess { o ->
                val count = if (o.query.isEmpty) c.dictionaryRepository.get().concepts.size else 0
                _state.update { it.copy(outcome = o, dictionaryCount = count, error = null) }
            }
            .onFailure { e -> _state.update { it.copy(error = e.message) } }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { SearchViewModel((this[APPLICATION_KEY] as FotoBulApp).container) }
        }
    }
}
