package tr.ktu.fotobul.ui.detail

import android.net.Uri
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import tr.ktu.fotobul.FotoBulApp

private data class TagRow(val root: String, val category: String, val z: Float, val score: Float, val gap: Float, val passes: Boolean)

/** Fotoğraf ve indekste aldığı Türkçe etiketler (test/hata ayıklama için skorlarıyla). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoDetailScreen(photoId: Long, onBack: () -> Unit) {
    val container = (LocalContext.current.applicationContext as FotoBulApp).container
    var uri by remember { mutableStateOf<Uri?>(null) }
    var tags by remember { mutableStateOf<List<TagRow>?>(null) }

    LaunchedEffect(photoId) {
        val dao = container.indexDatabase.dao()
        val dict = container.dictionaryRepository.get()
        uri = dao.uriOf(photoId)?.let(Uri::parse)
        tags = dao.tagsOf(photoId).mapNotNull { t ->
            val c = dict.byId[t.conceptId] ?: return@mapNotNull null
            TagRow(c.root, c.category, t.z, t.score, t.categoryGap, c.accepts(t.score, t.z) && t.categoryGap <= dict.maxRivalGap)
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Fotoğraf etiketleri") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
        )
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                AsyncImage(
                    model = uri, contentDescription = null, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                )
            }
            item {
                Text(
                    when {
                        tags == null -> "Yükleniyor…"
                        uri == null -> "Bu fotoğraf henüz indekslenmedi."
                        tags!!.isEmpty() -> "Kalibre skoru yüksek etiket yok."
                        else -> "✓ = bu kavram tek başına arandığında fotoğraf sonuçlarda çıkar (kavramın kendi eşiği geçildi ve rakip grubundaki en iyi kavramdan çok geride değil). Birden çok kavram arandığında, istenen kavramlar birbirine rakip sayılmaz."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
            items(tags.orEmpty()) { t ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(if (t.passes) "✓" else " ", Modifier.padding(end = 8.dp))
                    Text(t.root, Modifier.weight(1f), fontWeight = if (t.passes) FontWeight.Bold else FontWeight.Normal)
                    Text(t.category, Modifier.weight(0.7f), style = MaterialTheme.typography.bodySmall)
                    Text("z ${"%.1f".format(t.z)}", Modifier.weight(0.5f), style = MaterialTheme.typography.bodySmall)
                    Text("fark ${"%.3f".format(t.gap)}", Modifier.weight(0.6f), style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
            }
        }
    }
}
