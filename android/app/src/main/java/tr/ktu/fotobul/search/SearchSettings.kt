package tr.ktu.fotobul.search

/**
 * Aramanın genel ayarları. Eşikler (kavrama özel z ve ham skor, rakip farkı) sözlükte durur ve
 * bilgisayarda etiketli veriyle seçilir (bkz. ml/scripts/esik_secimi.py).
 */
data class SearchSettings(
    val maxResults: Int = 300,
) {
    companion object {
        /** Sözlükte rakip farkı yoksa kullanılır. */
        const val DEFAULT_RIVAL_GAP = 0.01f
    }
}
