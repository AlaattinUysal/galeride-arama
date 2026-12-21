package tr.ktu.fotobul.ui.personal

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tr.ktu.fotobul.AppContainer
import tr.ktu.fotobul.FotoBulApp
import tr.ktu.fotobul.data.index.CustomConceptSummary
import tr.ktu.fotobul.personal.PersonalConceptMath
import tr.ktu.fotobul.ui.common.GridPhoto

data class NewConceptState(
    val photos: List<GridPhoto> = emptyList(),
    val name: String = "",
    val group: String = "",
    /** Olumlu örnekler: kullanıcının seçtikleri ve onay turlarında "evet" dedikleri. */
    val selected: Set<Long> = emptySet(),
    /** Onay turlarında "hayır" denenler (olumsuz örnek; kavrama girmez, olumsuz rakibi oluşturur). */
    val rejected: Set<Long> = emptySet(),
    /** null: seçim aşaması; dolu: önizleme aşaması (eşleşecek fotoğraflar). */
    val preview: List<GridPhoto>? = null,
    /** Bu turda "Bunlar da X mi?" diye sorulanlar. */
    val questions: List<GridPhoto> = emptyList(),
    /** Bu turda "evet" diye işaretlenenler; turu bitirince geri kalan sorular "hayır" sayılır. */
    val answers: Set<Long> = emptySet(),
    /** Tamamlanan onay turu sayısı. */
    val round: Int = 0,
    val busy: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false,
) {
    val canPreview get() = name.isNotBlank() && selected.size >= PersonalConceptMath.MIN_EXAMPLES && !busy
}

/** Yol 2 ekranları: kişisel kavram listesi ve örnek fotoğrafla yeni kavram ekleme. */
class PersonalConceptViewModel(private val c: AppContainer) : ViewModel() {

    val concepts: StateFlow<List<CustomConceptSummary>> = c.indexDatabase.customDao().summaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Liste kartları için mevcut olumlu örneklerden en fazla üç küçük resim. */
    val thumbnails: StateFlow<Map<Long, List<GridPhoto>>> = concepts.map { summaries ->
        val examples = c.indexDatabase.customDao().positiveExamples(summaries.map { it.id })
            .groupBy { it.conceptId }.mapValues { (_, photos) -> photos.take(3) }
        val refs = c.indexDatabase.dao().photoRefs(examples.values.flatten().map { it.photoId }.distinct())
            .associateBy { it.id }
        examples.mapValues { (_, photos) -> photos.mapNotNull { e ->
            refs[e.photoId]?.let { GridPhoto(it.id, Uri.parse(it.uri)) }
        } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _state = MutableStateFlow(NewConceptState())
    val state: StateFlow<NewConceptState> = _state.asStateFlow()

    fun loadPhotos() {
        if (_state.value.photos.isNotEmpty()) return
        viewModelScope.launch {
            val refs = c.indexDatabase.dao().allPhotoRefs()
            _state.update { s -> s.copy(photos = refs.map { GridPhoto(it.id, Uri.parse(it.uri)) }) }
        }
    }

    fun onName(v: String) = _state.update { it.copy(name = v, error = null) }
    fun onGroup(v: String) = _state.update { it.copy(group = v, error = null) }
    fun toggle(id: Long) = _state.update { s ->
        if (id in s.selected) s.copy(selected = s.selected - id, error = null)
        else s.copy(selected = s.selected + id, rejected = s.rejected - id, error = null)
    }

    fun preview() {
        val s = _state.value
        if (!s.canPreview) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            runCatching { c.personalConcepts.preview(s.name, s.group, s.selected.toList(), s.rejected.toList()) }
                .onSuccess { p ->
                    val uris = s.photos.associateBy { it.id }
                    _state.update {
                        it.copy(
                            busy = false,
                            preview = p.photoIds.mapNotNull { id -> uris[id] },
                            questions = p.questions.mapNotNull { id -> uris[id] },
                            answers = emptySet(),
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.message) } }
        }
    }

    /** Onay turunda bir fotoğrafı "evet, bu da X" olarak işaretle / işareti kaldır. */
    fun toggleAnswer(id: Long) = _state.update { s ->
        s.copy(answers = if (id in s.answers) s.answers - id else s.answers + id)
    }

    /** Turu bitir: işaretlenenler örnek, işaretlenmeyenler olumsuz örnek olur; kavram yeniden hesaplanır. */
    fun submitRound() {
        val s = _state.value
        if (s.busy || s.questions.isEmpty()) return
        val asked = s.questions.map { it.id }.toSet()
        _state.update {
            it.copy(selected = it.selected + it.answers, rejected = it.rejected + (asked - it.answers),
                answers = emptySet(), round = it.round + 1)
        }
        preview()
    }

    fun backToSelection() = _state.update { it.copy(preview = null) }

    fun save() {
        val s = _state.value
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            // Bitirilmemiş turda "evet" denenler de örnek olur; işaretlenmeyenler sorulmamış sayılır.
            val positives = s.selected + s.answers
            runCatching { c.personalConcepts.create(s.name, s.group, positives.toList(), (s.rejected - positives).toList()) }
                .onSuccess { _state.update { it.copy(busy = false, saved = true) } }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.message, preview = null) } }
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch { c.personalConcepts.delete(id) }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { PersonalConceptViewModel((this[APPLICATION_KEY] as FotoBulApp).container) }
        }
    }
}
