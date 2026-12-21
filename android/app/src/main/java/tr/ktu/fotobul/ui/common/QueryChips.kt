package tr.ktu.fotobul.ui.common

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tr.ktu.fotobul.search.ParsedQuery
import tr.ktu.fotobul.search.TurkishText

enum class QueryChipKind { CONCEPT, DATE, PERSONAL, UNKNOWN }

@Composable
fun QueryChip(label: String, kind: QueryChipKind, compact: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val (container, content, icon) = when (kind) {
        QueryChipKind.CONCEPT -> Triple(colors.secondaryContainer, colors.onSecondaryContainer, Icons.AutoMirrored.Rounded.Label)
        QueryChipKind.DATE -> Triple(colors.tertiaryContainer, colors.onTertiaryContainer, Icons.Rounded.Event)
        QueryChipKind.PERSONAL -> Triple(colors.primaryContainer, colors.onPrimaryContainer, Icons.Rounded.Bookmark)
        QueryChipKind.UNKNOWN -> Triple(colors.errorContainer, colors.onErrorContainer, Icons.Rounded.Error)
    }
    Surface(shape = MaterialTheme.shapes.small, color = container, contentColor = content) {
        Row(Modifier.heightIn(min = if (compact) 28.dp else 32.dp)
            .padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, Modifier.size(18.dp))
            if (label.contains(" → ")) {
                Text(label.substringBefore(" → "), style = MaterialTheme.typography.labelLarge)
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(16.dp))
                Text(label.substringAfter(" → "), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            } else Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QueryChips(query: ParsedQuery, input: String) {
    val normalized = TurkishText.normalize(input)
    val chips = buildList {
        query.terms.forEach { term ->
            // Kişisel kavramların kimlikleri sözlükte negatiftir.
            val kind = if (term.conceptIds.any { it < 0 }) QueryChipKind.PERSONAL else QueryChipKind.CONCEPT
            add(Triple(term.text, term.label, kind))
        }
        query.dateLabels.forEach { add(Triple(it, it, QueryChipKind.DATE)) }
        query.unknown.forEach { add(Triple(it, "$it: tanınmadı", QueryChipKind.UNKNOWN)) }
    }.sortedBy { (text) -> normalized.indexOf(TurkishText.normalize(text)).let { if (it < 0) Int.MAX_VALUE else it } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Tanınan kelimeler", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.forEach { (_, label, kind) -> QueryChip(label, kind) }
        }
        if (chips.map { it.third }.distinct().size == QueryChipKind.entries.size) {
            val colors = MaterialTheme.colorScheme
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("kişisel kavram" to colors.primaryContainer, "tarih" to colors.tertiaryContainer,
                    "kavram" to colors.secondaryContainer, "tanınmadı" to colors.errorContainer).forEach { (name, color) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(Modifier.size(12.dp), shape = MaterialTheme.shapes.extraSmall, color = color) {}
                        Text(name, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        if (query.unknown.isNotEmpty() && !query.isEmpty) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Info, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("“${query.unknown.joinToString(", ")}” sözlükte yok; arama onu atlayarak yapıldı.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExampleQueries(queries: List<String>, onQuery: (String) -> Unit, centered: Boolean = false) {
    FlowRow(horizontalArrangement = if (centered) Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(8.dp)) {
        queries.forEach { query ->
            AssistChip(onClick = { onQuery(query) }, label = { Text(query) }, shape = MaterialTheme.shapes.small,
                modifier = Modifier.minimumInteractiveComponentSize(),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) })
        }
    }
}
