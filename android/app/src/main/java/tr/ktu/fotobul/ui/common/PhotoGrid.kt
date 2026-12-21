package tr.ktu.fotobul.ui.common

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.alpha
import tr.ktu.fotobul.R

data class GridPhoto(val id: Long, val uri: Uri, val indexed: Boolean = true, val matchBadge: String? = null)

fun LazyGridScope.photoItems(photos: List<GridPhoto>, onClick: ((Long) -> Unit)? = null, section: String = "") {
    items(photos, key = { "$section${it.id}" }) { photo -> PhotoCell(photo, onClick = onClick?.let { { it(photo.id) } }) }
}

fun LazyGridScope.fullWidth(content: @Composable () -> Unit) {
    item(span = { GridItemSpan(maxLineSpan) }) { content() }
}

@Composable
fun PhotoCell(photo: GridPhoto, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
    selected: Boolean? = null, suggestion: Boolean = false, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val shrink = selected == true && !suggestion
    val scale by animateFloatAsState(if (shrink) .88f else 1f, label = "Fotoğraf seçimi")
    val shape = if (shrink) MaterialTheme.shapes.medium else MaterialTheme.shapes.extraSmall
    val interaction = when {
        selected != null -> Modifier.toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick?.invoke() })
        onClick != null -> Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        else -> Modifier
    }
    Box(modifier.aspectRatio(1f).clip(shape).background(if (selected == true) colors.primaryContainer else colors.surfaceContainerHigh)
        .then(interaction).semantics {
            if (onClick != null || selected != null) contentDescription = if (suggestion) "Önerilen fotoğraf ${photo.id}" else "Fotoğraf ${photo.id}"
            if (selected != null) stateDescription = if (selected) "Seçili" else "Seçili değil"
            if (suggestion && selected == true) stateDescription = "Örnek olarak eklendi"
            if (!photo.indexed) stateDescription = "Henüz indekslenmedi"
        }) {
        AsyncImage(model = photo.uri, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().scale(scale).clip(shape))
        if (!photo.indexed) {
            Box(Modifier.matchParentSize().background(colors.surface.copy(alpha = .6f)))
            Icon(Icons.Rounded.HourglassEmpty, null, Modifier.align(Alignment.BottomEnd).padding(4.dp).size(16.dp), tint = colors.onSurfaceVariant)
        }
        photo.matchBadge?.let { badge ->
            Surface(Modifier.align(Alignment.BottomEnd).padding(4.dp), shape = CircleShape,
                color = colors.inverseSurface.copy(alpha = .88f), contentColor = colors.inverseOnSurface) {
                Text(badge, Modifier.heightIn(min = 20.dp).padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
            }
        }
        if (selected != null && !suggestion) {
            val ring = if (colors.surface.luminance() > .5f) colors.onPrimary else colors.onSurface
            if (selected) {
                Box(Modifier.matchParentSize().border(3.dp, colors.primary, shape))
                Surface(Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp), shape = CircleShape,
                    color = colors.primary, border = BorderStroke(2.dp, ring)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }
                }
            } else {
                Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp)
                    .border(2.dp, ring, CircleShape))
            }
        }
        if (suggestion) {
            if (selected == true) {
                Box(Modifier.matchParentSize().border(3.dp, colors.primary, shape))
                Surface(Modifier.align(Alignment.BottomStart).padding(4.dp), shape = CircleShape, color = colors.primary) {
                    Row(Modifier.padding(horizontal = 5.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(14.dp))
                        Text("eklendi", style = MaterialTheme.typography.labelSmall)
                    }
                }
            } else {
                Surface(Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp), shape = CircleShape,
                    color = colors.surfaceContainerLowest.copy(alpha = .92f)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(20.dp), tint = colors.primary)
                    }
                }
            }
        }
    }
}

/** İç bölüm, dıştaki tek kaydırılabilir ızgaranın bir tam genişlik öğesidir. */
@Composable
fun SectionPhotoGrid(photos: List<GridPhoto>, onClick: ((Long) -> Unit)? = null,
    suggestions: Boolean = false, enabled: Boolean = true,
    /** Dolu ise hücreler seçilebilir (onay kutusu gibi); değer seçili olanlar. */
    selectedIds: Set<Long>? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        photos.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { photo -> PhotoCell(photo, Modifier.weight(1f), onClick?.let { { it(photo.id) } },
                    selected = selectedIds?.let { photo.id in it }, suggestion = suggestions,
                    enabled = enabled) }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun PermissionRequest(onRequest: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val minimumHeight = maxHeight
        val tileSize = minOf(92.dp, (maxWidth - 88.dp) / 3)
        val compact = minimumHeight < 860.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().heightIn(min = minimumHeight).padding(horizontal = 24.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 24.dp else 32.dp)) {
                AppBrand(if (compact) Modifier else Modifier.padding(top = 32.dp))
                val samples = listOf(R.drawable.sample_sunset, R.drawable.sample_snowdogs,
                    R.drawable.sample_boybike, R.drawable.sample_oldladygirl, R.drawable.sample_sandkids, R.drawable.sample_hiker)
                val angles = listOf(-6f, 3f, -2f, 4f, -3f, 5f)
                Box(Modifier.fillMaxWidth().height(tileSize * 2 + 32.dp), contentAlignment = Alignment.Center) {
                    Column(Modifier.align(Alignment.TopCenter), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        repeat(2) { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                repeat(3) { col ->
                                    Surface(Modifier.size(tileSize).rotate(angles[row * 3 + col]),
                                        shape = MaterialTheme.shapes.large,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                        Image(painterResource(samples[row * 3 + col]), null, contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().alpha(.6f))
                                    }
                                }
                            }
                        }
                    }
                    Surface(Modifier.size(104.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(8.dp, MaterialTheme.colorScheme.surface)) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.ImageSearch, null, Modifier.size(44.dp)) }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Fotoğraflarını yazarak bul", style = MaterialTheme.typography.headlineMedium)
                    Text("Fotoğraflarını Türkçe arayabilmen için galerine erişmem gerekiyor. Fotoğrafların cihazından hiçbir zaman çıkmaz.",
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    PermissionFeature(Icons.Rounded.CloudOff, "İnternet gerekmez", "Fotoğraflar telefonunda bir kez indekslenir.")
                    PermissionFeature(Icons.Rounded.Bolt, "Arama anında", "Ararken model çalışmaz, sonuç milisaniyeler içinde gelir.")
                }
                Spacer(Modifier.weight(1f))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onRequest, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                        Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Galeriye erişim ver")
                    }
                    Text("İzni istediğin zaman telefonunun Ayarlar bölümünden geri alabilirsin.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun PermissionFeature(icon: ImageVector, title: String, description: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(Modifier.size(40.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
