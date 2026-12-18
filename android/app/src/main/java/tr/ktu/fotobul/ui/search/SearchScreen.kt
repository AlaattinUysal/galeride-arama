package tr.ktu.fotobul.ui.search

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import tr.ktu.fotobul.data.gallery.MediaAccess
import tr.ktu.fotobul.data.gallery.MediaPermissions
import tr.ktu.fotobul.search.SearchOutcome
import tr.ktu.fotobul.ui.common.GridPhoto
import tr.ktu.fotobul.ui.common.PermissionRequest
import tr.ktu.fotobul.ui.common.PhotoGrid
import tr.ktu.fotobul.ui.common.fullWidth
import tr.ktu.fotobul.ui.common.photoItems

@Composable
fun SearchScreen(
    onOpenPhoto: (Long) -> Unit,
    viewModel: SearchViewModel = viewModel(factory = SearchViewModel.Factory),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.onAccessChanged(MediaPermissions.access(context))
    }
    LifecycleResumeEffect(Unit) {
        viewModel.onAccessChanged(MediaPermissions.access(context))
        onPauseOrDispose { }
    }
    val request = { launcher.launch(MediaPermissions.required()) }

    Scaffold(
        topBar = {
            if (state.access != MediaAccess.NONE) {
                SearchHeader(state, viewModel::onQueryChange, viewModel::applySuggestion, viewModel::reindex)
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.access == MediaAccess.NONE -> PermissionRequest(onRequest = request)
                state.query.isBlank() -> PhotoGrid(state.gallery, onOpenPhoto, header = {
                    fullWidth {
                        Column(Modifier.padding(8.dp)) {
                            Text(if (state.galleryLoaded) "${state.gallery.size} fotoğraf" else "Galeri yükleniyor…", style = MaterialTheme.typography.titleSmall)
                            if (state.access == MediaAccess.PARTIAL) {
                                Text("Yalnızca seçtiğin fotoğraflara erişim var.", style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(onClick = request) { Text("Tüm fotoğraflara izin ver") }
                            }
                        }
                    }
                })
                else -> Results(state.outcome, onOpenPhoto)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchHeader(
    state: SearchUiState,
    onQuery: (String) -> Unit,
    onSuggestion: (String) -> Unit,
    onReindex: () -> Unit,
) {
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Ara: sahilde gün batımı, geçen yaz kar…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Clear, contentDescription = "Temizle") }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { focus.clearFocus() }),
        )
        if (state.suggestions.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(state.suggestions) { s -> SuggestionChip(onClick = { onSuggestion(s) }, label = { Text(s) }) }
            }
        }
        state.outcome?.query?.let { q ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                q.terms.forEach { t ->
                    AssistChip(onClick = {}, label = { Text(t.label) },
                        leadingIcon = { Icon(Icons.Filled.Sell, null, Modifier.padding(0.dp)) })
                }
                q.dateLabels.forEach { d ->
                    AssistChip(onClick = {}, label = { Text(d) },
                        leadingIcon = { Icon(Icons.Filled.CalendarMonth, null) })
                }
                q.unknown.forEach { u ->
                    AssistChip(
                        onClick = {}, label = { Text("$u: tanınmadı") },
                        leadingIcon = { Icon(Icons.Filled.HelpOutline, null) },
                        colors = AssistChipDefaults.assistChipColors(
                            labelColor = MaterialTheme.colorScheme.error,
                            leadingIconContentColor = MaterialTheme.colorScheme.error,
                        ),
                    )
                }
            }
        }
        IndexStatus(state, onReindex)
    }
}

@Composable
private fun IndexStatus(state: SearchUiState, onReindex: () -> Unit) {
    val p = state.progress
    if (p.running && p.total > 0) {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            LinearProgressIndicator(progress = { p.done / p.total.toFloat() }, modifier = Modifier.fillMaxWidth())
            Text(
                "İndeksleniyor: ${p.done} / ${p.total}" +
                    (if (p.avgMsPerPhoto > 0) " · ${"%.0f".format(p.avgMsPerPhoto)} ms/fotoğraf" else ""),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (p.running) "İndeks hazırlanıyor…" else "${state.indexedCount} fotoğraf aranabilir" +
                    (if (p.avgMsPerPhoto > 0) " · son indeksleme ${"%.0f".format(p.avgMsPerPhoto)} ms/fotoğraf" else ""),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onReindex) { Icon(Icons.Filled.Refresh, contentDescription = "Galeriyi yeniden tara") }
        }
    }
}

@Composable
private fun Results(outcome: SearchOutcome?, onOpenPhoto: (Long) -> Unit) {
    if (outcome == null) return
    val full = outcome.results.map { GridPhoto(it.photoId, it.uri) }
    val partial = outcome.partialResults.map { GridPhoto(it.photoId, it.uri) }
    val terms = outcome.query.terms.size
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 96.dp),
        contentPadding = PaddingValues(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        fullWidth {
            Text(
                when {
                    outcome.query.isEmpty -> "Sorgudaki kelimelerin hiçbiri sözlükte yok."
                    full.isEmpty() && terms > 1 -> "Tüm kelimeleri birlikte içeren fotoğraf bulunamadı."
                    full.isEmpty() -> "Sonuç bulunamadı."
                    else -> "${full.size} sonuç · ${outcome.elapsedMs} ms (model çalışmadan)"
                },
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(8.dp),
            )
        }
        photoItems(full, onOpenPhoto, "tam-")
        if (partial.isNotEmpty()) {
            fullWidth {
                Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 8.dp)) {
                    HorizontalDivider()
                    Text(
                        "Kısmen eşleşenler (${partial.size})",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Text("Sorgudaki kavramların yalnızca bir kısmını içeriyor.", style = MaterialTheme.typography.bodySmall)
                }
            }
            photoItems(partial, onOpenPhoto, "kismi-")
        }
    }
}
