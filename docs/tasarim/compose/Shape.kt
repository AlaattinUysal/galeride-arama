package tr.ktu.fotobul.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val FotoBulShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),   // fotoğraf küçük resmi, metin alanı
    small = RoundedCornerShape(8.dp),        // çip, kavram küçük resmi
    medium = RoundedCornerShape(12.dp),      // kart, seçili fotoğraf
    large = RoundedCornerShape(16.dp),       // ayrıntı fotoğrafı, FAB, bölüm kutusu
    extraLarge = RoundedCornerShape(28.dp),  // arama kutusu
)
