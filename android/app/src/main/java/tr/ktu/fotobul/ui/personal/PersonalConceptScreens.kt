package tr.ktu.fotobul.ui.personal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import tr.ktu.fotobul.data.index.CustomConceptSummary
import tr.ktu.fotobul.personal.PersonalConceptMath
import tr.ktu.fotobul.ui.common.*
import tr.ktu.fotobul.ui.theme.conceptTitle

@Composable
fun PersonalConceptsScreen(onBack: () -> Unit, onNew: () -> Unit,
    viewModel: PersonalConceptViewModel = viewModel(factory = PersonalConceptViewModel.Factory)) {
    val concepts by viewModel.concepts.collectAsStateWithLifecycle()
    val thumbnails by viewModel.thumbnails.collectAsStateWithLifecycle()
    PersonalConceptsContent(concepts, thumbnails, onBack, onNew, viewModel::delete)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PersonalConceptsContent(concepts: List<CustomConceptSummary>, thumbnails: Map<Long, List<GridPhoto>>,
    onBack: () -> Unit, onNew: () -> Unit, onDelete: (Long) -> Unit) {
    Scaffold(topBar = {
        TopAppBar(title = { Text("Kişisel kavramlarım") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri") }
        })
    }, floatingActionButton = {
        ExtendedFloatingActionButton(onClick = onNew, icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("Yeni kavram") },
            containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Info, null, Modifier.size(24.dp))
                        Text("Galerinden birkaç örnek fotoğraf seçerek kendi kavramını tanımla (ör. “Boncuk”, “annemin evi”). Sonra Türkçe arayabilirsin: “Boncuk'la sahilde”.",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (concepts.isEmpty()) item {
                EmptyState(Icons.Rounded.BookmarkAdd, "Henüz kavramın yok",
                    "Evcil hayvanın, bir yer ya da bir eşya… En az ${PersonalConceptMath.MIN_EXAMPLES} örnek fotoğraf seçmen yeterli.",
                    Modifier.fillParentMaxHeight(.72f).wrapContentHeight().padding(horizontal = 8.dp))
            }
            items(concepts, key = { it.id }) { concept ->
                OutlinedCard(shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(concept.name, style = MaterialTheme.typography.conceptTitle)
                                    if (concept.groupName.isNotBlank()) Surface(shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                                        Text(concept.groupName, Modifier.heightIn(min = 24.dp).padding(horizontal = 8.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Text("${concept.positives} örnek" + if (concept.negatives > 0) " · ${concept.negatives} “bu değil”" else "",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onDelete(concept.id) }) { Icon(Icons.Rounded.Delete, "${concept.name} kavramını sil") }
                        }
                        if (thumbnails[concept.id].orEmpty().isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            thumbnails[concept.id].orEmpty().take(3).forEach { photo ->
                                AsyncImage(model = photo.uri, contentDescription = null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(72.dp).clip(MaterialTheme.shapes.small))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NewPersonalConceptScreen(onDone: () -> Unit,
    viewModel: PersonalConceptViewModel = viewModel(factory = PersonalConceptViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.loadPhotos() }
    LaunchedEffect(state.saved) { if (state.saved) onDone() }
    NewPersonalConceptContent(state, onDone, viewModel::onName, viewModel::onGroup, viewModel::toggle,
        viewModel::preview, viewModel::backToSelection, viewModel::toggleAnswer, viewModel::submitRound, viewModel::save)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewPersonalConceptContent(s: NewConceptState, onDone: () -> Unit, onName: (String) -> Unit,
    onGroup: (String) -> Unit, onToggle: (Long) -> Unit, onPreview: () -> Unit, onSelection: () -> Unit,
    onAnswer: (Long) -> Unit, onSubmitRound: () -> Unit, onSave: () -> Unit) {
    val focus = LocalFocusManager.current
    val preview = s.preview
    val selectionGrid = rememberLazyGridState()
    val previewGrid = rememberLazyGridState()
    BackHandler(preview != null && !s.busy) { onSelection() }
    Scaffold(modifier = Modifier.imePadding(), topBar = {
        TopAppBar(title = { Text(if (preview == null) "Yeni kavram" else "Önizleme: ${s.name}") }, navigationIcon = {
            IconButton(onClick = { if (preview == null) onDone() else onSelection() }, enabled = !s.busy) {
                Icon(if (preview == null) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                    if (preview == null) "Kapat" else "Örnek seçimine dön")
            }
        })
    }, bottomBar = {
        if (preview == null) BottomAppBar(containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${s.selected.size} fotoğraf seçildi", style = MaterialTheme.typography.titleMedium)
                val missing = (PersonalConceptMath.MIN_EXAMPLES - s.selected.size).coerceAtLeast(0)
                Text(if (missing > 0) "en az ${PersonalConceptMath.MIN_EXAMPLES} gerekli · $missing tane daha seç" else "en az ${PersonalConceptMath.MIN_EXAMPLES}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (missing > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { focus.clearFocus(); onPreview() }, enabled = s.canPreview,
                modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Visibility, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(if (s.busy) "Hesaplanıyor…" else "Önizle")
            }
        }
    }) { padding ->
        LazyVerticalGrid(columns = GridCells.Fixed(4), state = if (preview == null) selectionGrid else previewGrid,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (preview == null) 0.dp else 8.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize().padding(padding)) {
            if (preview == null) {
                fullWidth {
                    Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(s.name, onName, Modifier.fillMaxWidth(), singleLine = true, enabled = !s.busy,
                            shape = MaterialTheme.shapes.extraSmall, label = { Text("Kavram adı (ör. Boncuk)") })
                        OutlinedTextField(s.group, onGroup, Modifier.fillMaxWidth(), singleLine = true, enabled = !s.busy,
                            shape = MaterialTheme.shapes.extraSmall, label = { Text("Grup (isteğe bağlı, ör. kedilerim)") })
                        Text("Örnek fotoğrafları seç", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
                        Text("Kavramı en iyi gösteren fotoğraflara dokun.", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        s.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
                items(s.photos, key = { it.id }) { photo ->
                    PhotoCell(photo, onClick = { focus.clearFocus(); onToggle(photo.id) }, selected = photo.id in s.selected, enabled = !s.busy)
                }
            } else {
                fullWidth {
                    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(buildAnnotatedString {
                            append("“${s.name}” ile ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("${preview.size} fotoğraf") }
                            append(" eşleşecek (seçtiğin ${s.selected.size} örnek dahil")
                            if (s.rejected.isNotEmpty()) append(", ${s.rejected.size} “bu değil” hariç")
                            append(").")
                        }, style = MaterialTheme.typography.bodyLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onSelection, enabled = !s.busy, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Örnekleri değiştir") }
                            Button(onClick = onSave, enabled = !s.busy, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                                Text(if (s.busy) "Kaydediliyor…" else "Kaydet")
                            }
                        }
                        s.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        Text("Eşleşenler", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                photoItems(preview, section = "onizleme-")
                if (s.questions.isNotEmpty() || s.round > 0) fullWidth {
                    if (s.questions.isNotEmpty()) SectionBox(Modifier.padding(top = 12.dp)) {
                        Text("Bunlar da “${s.name}” mı?" + if (s.round > 0) " · ${s.round + 1}. tur" else "",
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Doğru olanlara dokun. Devam ettiğinde işaretlemediklerin “bu değil” sayılır. " +
                            "Kaydet dersen yalnızca işaretlediklerin eklenir.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SectionPhotoGrid(s.questions, onAnswer, suggestions = true, enabled = !s.busy,
                            selectedIds = s.answers)
                        Button(onClick = onSubmitRound, enabled = !s.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(when {
                                s.busy -> "Hesaplanıyor…"
                                s.answers.isEmpty() -> "Hiçbiri değil, devam et"
                                else -> "${s.answers.size} evet, devam et"
                            })
                        }
                    } else if (s.round > 0) Text("Sorulacak benzer fotoğraf kalmadı. Kavramı kaydedebilirsin.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
