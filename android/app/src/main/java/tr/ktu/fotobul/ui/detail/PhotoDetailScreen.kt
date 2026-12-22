package tr.ktu.fotobul.ui.detail

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import tr.ktu.fotobul.FotoBulApp
import tr.ktu.fotobul.personal.PersonalConceptRepository
import tr.ktu.fotobul.ui.common.QueryChip
import tr.ktu.fotobul.ui.common.QueryChipKind
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class TagRow(
    val conceptId: Int, val root: String, val category: String, val z: Float, val score: Float, val gap: Float,
    val passes: Boolean, val rejected: Boolean,
)

@Composable
fun PhotoDetailScreen(photoId: Long, onBack: () -> Unit) {
    val container = (LocalContext.current.applicationContext as FotoBulApp).container
    var uri by remember(photoId) { mutableStateOf<Uri?>(null) }
    var takenAt by remember(photoId) { mutableStateOf<Long?>(null) }
    var tags by remember(photoId) { mutableStateOf<List<TagRow>?>(null) }
    var indexed by remember(photoId) { mutableStateOf(false) }
    var error by remember(photoId) { mutableStateOf<String?>(null) }
    var reload by remember(photoId) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(photoId, reload) {
        runCatching {
            val dao = container.indexDatabase.dao()
            val dict = container.dictionaryRepository.get()
            val ref = dao.photoRefs(listOf(photoId)).firstOrNull()
            indexed = ref != null
            uri = ref?.uri?.let(Uri::parse) ?: ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, photoId)
            takenAt = ref?.takenAt
            val rejected = container.indexDatabase.customDao().rejectedConceptsOf(photoId).toSet()
            // Mevcut etiket kabulü ve örneklerin önceliği aynen korunur.
            val examples = container.indexDatabase.customDao().conceptsWithExample(photoId).map { -it.toInt() }.toSet()
            val stored = dao.tagsOf(photoId).mapNotNull { t ->
                val c = dict.byId[t.conceptId] ?: return@mapNotNull null
                val passes = (c.accepts(t.score, t.z) && t.categoryGap <= (c.rivalGap ?: dict.maxRivalGap)) || c.id in examples
                TagRow(c.id, c.root, c.category, t.z, t.score, t.categoryGap, passes, c.id in rejected)
            }
            val missing = ((examples + rejected) - stored.map { it.conceptId }.toSet()).mapNotNull { id ->
                dict.byId[id]?.let { c -> TagRow(c.id, c.root, c.category, Float.NaN, Float.NaN, Float.NaN, id in examples, id in rejected) }
            }
            tags = (missing + stored).sortedByDescending { it.category == PersonalConceptRepository.CATEGORY && it.passes }
        }.onFailure { error = it.message ?: "Fotoğraf bilgileri okunamadı." }
    }
    PhotoDetailContent(uri, takenAt, tags, indexed, error, onBack) { tag ->
        scope.launch {
            runCatching { container.personalConcepts.reject(photoId, tag.conceptId) }
                .onSuccess { reload++ }
                .onFailure { error = it.message ?: "Etiket çıkarılamadı." }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhotoDetailContent(uri: Uri?, takenAt: Long?, tags: List<TagRow>?, indexed: Boolean,
    error: String?, onBack: () -> Unit, onReject: (TagRow) -> Unit) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    var technical by rememberSaveable(uri) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val date = takenAt?.takeIf { it > 0 }?.let {
        DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("tr"))
            .format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
    } ?: "Fotoğraf ayrıntısı"
    Scaffold(modifier = Modifier.nestedScroll(scroll.nestedScrollConnection), topBar = {
        TopAppBar(title = { Text(date) }, scrollBehavior = scroll,
            colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer),
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri") } },
            actions = {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Diğer seçenekler") }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(if (technical) "Teknik ayrıntıları kapat" else "Teknik ayrıntıları aç") },
                            onClick = { menu = false; technical = !technical }, leadingIcon = { Icon(Icons.Rounded.Tune, null) })
                    }
                }
            })
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            item {
                AsyncImage(model = uri, contentDescription = "Fotoğraf", contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).aspectRatio(4f / 3f).clip(MaterialTheme.shapes.large))
            }
            item {
                Column(Modifier.padding(top = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Bu fotoğrafta", style = MaterialTheme.typography.titleLarge)
                    Text("Yanlış bir etiketi “değil” ile çıkar; fotoğraf o kavramın aramasından çıkar.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                    if (tags == null || !indexed || tags.none { it.passes || it.rejected }) Text(
                        when { tags == null -> "Yükleniyor…"; !indexed -> "Bu fotoğraf henüz indekslenmedi."; else -> "Bu fotoğraf için eşleşen etiket yok." },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(tags.orEmpty().filter { it.passes || it.rejected }, key = { it.conceptId }) { tag ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (tag.category == PersonalConceptRepository.CATEGORY && !tag.rejected) {
                            QueryChip(tag.root, QueryChipKind.PERSONAL, compact = true)
                        } else Text(tag.root, style = MaterialTheme.typography.bodyLarge,
                            color = if (tag.rejected) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            textDecoration = if (tag.rejected) TextDecoration.LineThrough else null)
                        Text(if (tag.rejected) "çıkarıldı · bu kavramın aramasında görünmeyecek"
                            else if (tag.category == PersonalConceptRepository.CATEGORY) "kişisel kavram" else categoryLabel(tag.category),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (tag.rejected) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!tag.rejected) TextButton(onClick = { onReject(tag) },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
                        Icon(Icons.Rounded.Close, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("değil")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (!tags.isNullOrEmpty()) item {
                Surface(Modifier.fillMaxWidth().padding(top = 24.dp).animateContentSize(), shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column {
                        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Teknik ayrıntıları aç veya kapat") { technical = !technical }
                            .heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Teknik ayrıntılar", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Icon(if (technical) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                if (technical) "Ayrıntıları kapat" else "Ayrıntıları aç")
                        }
                        if (technical) TechnicalDetails(tags)
                    }
                }
            }
        }
    }
}

@Composable
private fun TechnicalDetails(tags: List<TagRow>) {
    val numericStyle = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Etiket", "Kategori", "z skoru", "Rakip farkı").forEachIndexed { i, label ->
                Text(label, Modifier.weight(if (i == 0) 1.2f else 1f), style = MaterialTheme.typography.labelSmall,
                    textAlign = if (i >= 2) TextAlign.End else TextAlign.Start)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        tags.forEach { tag ->
            val personal = tag.category == PersonalConceptRepository.CATEGORY
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tag.root, Modifier.weight(1.2f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                Text(if (personal) "kişisel" else categoryLabel(tag.category),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text(if (personal || !tag.z.isFinite()) "—" else "%.1f".format(tag.z),
                    Modifier.weight(1f), style = numericStyle, textAlign = TextAlign.End)
                Text(if (personal || !tag.gap.isFinite()) "—" else "%.3f".format(tag.gap),
                    Modifier.weight(1f), style = numericStyle, textAlign = TextAlign.End)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        val personal = tags.filter { it.category == PersonalConceptRepository.CATEGORY }
        if (personal.isNotEmpty()) {
            Text("Kişisel kavramlar z skoru yerine örneklere benzerlikle eşleşir." +
                personal.filter { it.score.isFinite() }.joinToString(prefix = " ", separator = "; ") { "${it.root}: ${"%.2f".format(it.score)}" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Sözlükteki ASCII kategori anahtarlarının ekranda gösterilen Türkçe adları. */
private val CATEGORY_LABELS = mapOf(
    "doga" to "doğa", "esya" to "eşya", "mekan" to "mekân", "ulasim" to "ulaşım",
)

private fun categoryLabel(key: String) = CATEGORY_LABELS[key] ?: key
