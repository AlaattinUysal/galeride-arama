package tr.ktu.fotobul.ui.search

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import tr.ktu.fotobul.R
import tr.ktu.fotobul.data.gallery.MediaAccess
import tr.ktu.fotobul.data.gallery.MediaPermissions
import tr.ktu.fotobul.search.SearchOutcome
import tr.ktu.fotobul.ui.common.*

@Composable
fun SearchScreen(onOpenPhoto: (Long) -> Unit, onOpenPersonal: () -> Unit,
    viewModel: SearchViewModel = viewModel(factory = SearchViewModel.Factory)) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.onAccessChanged(MediaPermissions.access(context))
    }
    LifecycleResumeEffect(Unit) {
        viewModel.onAccessChanged(MediaPermissions.access(context))
        onPauseOrDispose { }
    }
    SearchContent(state, onOpenPhoto, onOpenPersonal, viewModel::onQueryChange,
        viewModel::applySuggestion, viewModel::reindex) { launcher.launch(MediaPermissions.required()) }
}

@Composable
internal fun SearchContent(state: SearchUiState, onOpenPhoto: (Long) -> Unit, onOpenPersonal: () -> Unit,
    onQuery: (String) -> Unit, onSuggestion: (String) -> Unit, onReindex: () -> Unit, onRequest: () -> Unit) {
    val focus = LocalFocusManager.current
    BackHandler(state.query.isNotEmpty()) { onQuery(""); focus.clearFocus() }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val outcome = state.outcome
    var showPartial by remember(outcome?.query) { mutableStateOf(false) }
    LaunchedEffect(state.query.isBlank()) { gridState.scrollToItem(0) }
    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (state.access == MediaAccess.NONE) {
                PermissionRequest(onRequest)
            } else {
                LazyVerticalGrid(columns = GridCells.Fixed(4), state = gridState,
                    contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxSize()) {
                    fullWidth {
                        Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SearchHeader(state, onQuery, onSuggestion, onOpenPersonal, onReindex)
                            state.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                    if (state.query.isBlank()) {
                        fullWidth {
                            Column(Modifier.padding(bottom = 4.dp)) {
                                if (state.access == MediaAccess.PARTIAL) {
                                    Text("Yalnızca seçtiğin fotoğraflara erişim var.", style = MaterialTheme.typography.bodySmall)
                                    OutlinedButton(onClick = onRequest) { Text("Tüm fotoğraflara izin ver") }
                                }
                                Text(if (state.galleryLoaded) "Tüm fotoğraflar" else "Galeri yükleniyor…",
                                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        items(state.gallery, key = { it.id }) { photo ->
                            PhotoCell(photo.copy(indexed = photo.id in state.indexedIds), onClick = { onOpenPhoto(photo.id) })
                        }
                    } else if (outcome != null) {
                        if (outcome.results.isEmpty()) {
                            fullWidth {
                                NoResults(outcome, state.dictionaryCount, onQuery, onOpenPersonal,
                                    onPartial = { showPartial = true; scope.launch { gridState.animateScrollToItem(2) } })
                            }
                        } else {
                            fullWidth { ResultsHeading(outcome) }
                            photoItems(outcome.results.map { GridPhoto(it.photoId, it.uri) }, onOpenPhoto, "tam-")
                        }
                        if (outcome.partialResults.isNotEmpty() && (outcome.results.isNotEmpty() || showPartial)) {
                            fullWidth {
                                SectionBox(Modifier.padding(top = 12.dp)) {
                                    Text("Kısmen eşleşenler (${outcome.partialResults.size})", style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold)
                                    Text("Sorgudaki kavramların yalnızca bir kısmını içeriyor.", style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    SectionPhotoGrid(outcome.partialResults.map {
                                        GridPhoto(it.photoId, it.uri, matchBadge = "${it.matchedTerms}/${outcome.query.terms.size}")
                                    }, onOpenPhoto)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchHeader(state: SearchUiState, onQuery: (String) -> Unit, onSuggestion: (String) -> Unit,
    onOpenPersonal: () -> Unit, onReindex: () -> Unit) {
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.query.isBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppBrand(Modifier.weight(1f), subtitle = true)
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Diğer seçenekler") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Kişisel kavramlarım") }, onClick = { menu = false; onOpenPersonal() },
                            leadingIcon = { Icon(Icons.Rounded.Bookmark, null) })
                        DropdownMenuItem(text = { Text("Galeriyi yeniden tara") }, enabled = !state.progress.running,
                            onClick = { menu = false; onReindex() }, leadingIcon = { Icon(Icons.Rounded.Refresh, null) })
                    }
                }
            }
        }
        TextField(value = state.query, onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.extraLarge,
            placeholder = { Text("Ara: sahilde gün batımı, geçen yaz kar…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = {
                if (state.query.isNotEmpty()) IconButton(onClick = { onQuery(""); focus.clearFocus() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Aramadan geri dön")
                } else Icon(Icons.Rounded.Search, null)
            },
            trailingIcon = if (state.query.isNotEmpty()) ({
                IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, "Aramayı temizle") }
            }) else null,
            singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            colors = TextFieldDefaults.colors(focusedContainerColor = colors.surfaceContainerHigh,
                unfocusedContainerColor = colors.surfaceContainerHigh,
                focusedIndicatorColor = colors.surface.copy(alpha = 0f), unfocusedIndicatorColor = colors.surface.copy(alpha = 0f)))
        if (state.query.isBlank()) {
            ExampleQueries(listOf("karda köpek", "sahilde gün batımı", "bisikletli çocuk", "geçen yaz"), onQuery)
            IndexStatus(state, onReindex, onOpenPersonal)
        } else {
            state.outcome?.query?.let { QueryChips(it, state.query) }
            if (state.suggestions.isNotEmpty()) {
                val prefix = state.query.substringAfterLast(' ')
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.suggestions) { suggestion ->
                        SuggestionChip(onClick = { onSuggestion(suggestion) },
                            modifier = Modifier.minimumInteractiveComponentSize(), shape = MaterialTheme.shapes.small,
                            border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
                            icon = { Icon(Icons.Rounded.NorthWest, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant) },
                            label = { Text(buildAnnotatedString {
                                val length = prefix.length.coerceAtMost(suggestion.length)
                                append(suggestion.take(length))
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(suggestion.drop(length)) }
                            }, color = colors.onSurfaceVariant) })
                    }
                }
            }
            if (state.outcome?.results?.isNotEmpty() == true) HorizontalDivider(color = colors.outlineVariant)
        }
    }
}

@Composable
private fun IndexStatus(state: SearchUiState, onReindex: () -> Unit, onOpenPersonal: () -> Unit) {
    val p = state.progress
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("${state.indexedCount} fotoğraf aranabilir", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onReindex, enabled = !p.running) { Icon(Icons.Rounded.Refresh, "Galeriyi yeniden tara") }
            FilledTonalButton(onClick = onOpenPersonal, contentPadding = PaddingValues(start = 16.dp, end = 24.dp)) {
                Icon(Icons.Rounded.Bookmark, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Kavramlarım")
            }
        }
        if (p.running) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Sync, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(buildAnnotatedString {
                            append("İndeksleniyor: ${p.done} / ${p.total}")
                            if (p.avgMsPerPhoto > 0) withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Normal)) {
                                append(" · ${"%.0f".format(p.avgMsPerPhoto)} ms/fotoğraf")
                            }
                        }, style = MaterialTheme.typography.labelLarge)
                    }
                    if (p.total > 0) LinearProgressIndicator(progress = { (p.done / p.total.toFloat()).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultsHeading(outcome: SearchOutcome) {
    FlowRow(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("Tam eşleşenler") }
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(" · ${outcome.results.size} sonuç") }
        }, style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Rounded.Bolt, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.tertiary)
            Text("${outcome.elapsedMs} ms (model çalışmadan)", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NoResults(outcome: SearchOutcome, dictionaryCount: Int, onQuery: (String) -> Unit,
    onOpenPersonal: () -> Unit, onPartial: () -> Unit) {
    val unknownOnly = outcome.query.isEmpty
    val appName = stringResource(R.string.app_name)
    EmptyState(Icons.Rounded.SearchOff,
        title = if (unknownOnly) "Sorgudaki kelimelerin hiçbiri sözlükte yok." else "Tüm kelimeleri birlikte içeren fotoğraf bulunamadı.",
        description = if (unknownOnly) "$appName $dictionaryCount Türkçe kavram tanıyor: nesne, yer, renk ve olay adlarıyla dene."
            else "Bir kelimeyi çıkarmayı dene ya da kısmen eşleşenlere göz at.",
        modifier = Modifier.padding(top = 92.dp, bottom = 24.dp)) {
        if (unknownOnly) {
            Spacer(Modifier.height(8.dp))
            Text("Bunları dene", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ExampleQueries(listOf("köpek", "sahil", "gün batımı", "kırmızı araba"), onQuery, centered = true)
            TextButton(onClick = onOpenPersonal) {
                Icon(Icons.Rounded.Bookmark, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text("Kendi kavramını tanımla")
            }
        } else {
            if (outcome.partialResults.isNotEmpty()) FilledTonalButton(onClick = onPartial) {
                Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Kısmen eşleşenleri göster (${outcome.partialResults.size})")
            }
            val reduced = reducedQueries(outcome)
            if (reduced.isNotEmpty()) {
                Text("Daha az kelimeyle ara", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ExampleQueries(reduced, onQuery, centered = true)
            }
        }
    }
}

/** Eşleşme kurallarına dokunmadan, yalnızca yeni sorgu önerileri üretir. */
internal fun reducedQueries(outcome: SearchOutcome): List<String> {
    val parts = outcome.query.terms.map { it.text } + outcome.query.dateLabels
    return parts.indices.reversed().map { removed -> parts.filterIndexed { i, _ -> i != removed }.joinToString(" ") }
        .filter { it.isNotBlank() }.distinct()
}
