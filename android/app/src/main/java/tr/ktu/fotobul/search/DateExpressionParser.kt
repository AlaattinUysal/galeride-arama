package tr.ktu.fotobul.search

import java.time.LocalDate
import java.time.ZoneId

/**
 * Tarih filtresi. [from]/[to] epoch ms (dahil), [months] 1..12 ay kümesi (yıl bağımsız).
 * Hepsi null ise filtre yoktur.
 */
data class DateFilter(val from: Long? = null, val to: Long? = null, val months: Set<Int>? = null) {
    fun accepts(takenAtMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (from != null && takenAtMillis < from) return false
        if (to != null && takenAtMillis > to) return false
        if (months != null) {
            val m = java.time.Instant.ofEpochMilli(takenAtMillis).atZone(zone).monthValue
            if (m !in months) return false
        }
        return true
    }

    /** İki ifadeyi birleştirir ("2024" + "yaz" -> 2024 yılı, haziran-ağustos). */
    fun and(other: DateFilter): DateFilter = DateFilter(
        from = listOfNotNull(from, other.from).maxOrNull(),
        to = listOfNotNull(to, other.to).minOrNull(),
        months = when {
            months == null -> other.months
            other.months == null -> months
            else -> months intersect other.months
        },
    )
}

/** Türkçe tarih ifadelerini kurallarla tanır: "dün", "geçen yaz", "2024'te", "ocak ayında"... */
class DateExpressionParser(private val zone: ZoneId = ZoneId.systemDefault()) {

    data class Match(val consumed: Int, val filter: DateFilter, val label: String)

    private val monthNames = listOf(
        "ocak", "şubat", "mart", "nisan", "mayıs", "haziran",
        "temmuz", "ağustos", "eylül", "ekim", "kasım", "aralık",
    )
    private val seasons: Map<String, Set<Int>> = mapOf(
        "kış" to setOf(12, 1, 2),
        "ilkbahar" to setOf(3, 4, 5),
        "bahar" to setOf(3, 4, 5),
        "yaz" to setOf(6, 7, 8),
        "sonbahar" to setOf(9, 10, 11),
    )
    private val yearRegex = Regex("^((?:19|20)\\d\\d)([a-zçğıöşü]*)$")

    private fun day(d: LocalDate) = DateFilter(startOf(d), endOf(d))
    private fun startOf(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun endOf(d: LocalDate) = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    private fun range(a: LocalDate, b: LocalDate) = DateFilter(startOf(a), endOf(b))

    private fun word(token: String, root: String) = SuffixMatcher.matches(token, root)
    private fun seasonOf(token: String): String? = seasons.keys.firstOrNull { word(token, it) || token == it + "ın" || token == it + "in" }

    /** Mevsimin [year] yılındaki aralığı (kış: önceki yılın aralık ayından şubata). */
    private fun seasonRange(season: String, year: Int): DateFilter = when (season) {
        "kış" -> range(LocalDate.of(year - 1, 12, 1), LocalDate.of(year, 3, 1).minusDays(1))
        "ilkbahar", "bahar" -> range(LocalDate.of(year, 3, 1), LocalDate.of(year, 5, 31))
        "yaz" -> range(LocalDate.of(year, 6, 1), LocalDate.of(year, 8, 31))
        else -> range(LocalDate.of(year, 9, 1), LocalDate.of(year, 11, 30))
    }

    /** "geçen yaz": bitmiş en son yaz. */
    private fun lastSeason(season: String, today: LocalDate): DateFilter {
        var y = today.year + (if (season == "kış" && today.monthValue == 12) 1 else 0)
        while (true) {
            val r = seasonRange(season, y)
            if (r.to!! < startOf(today)) return r
            y--
        }
    }

    fun match(tokens: List<String>, i: Int, today: LocalDate): Match? {
        val t = tokens[i]
        val next = tokens.getOrNull(i + 1)

        if (word(t, "bugün")) return Match(1, day(today), "bugün")
        if (word(t, "dün")) return Match(1, day(today.minusDays(1)), "dün")

        if ((t == "bu" || t == "geçen") && next != null) {
            val last = t == "geçen"
            when {
                word(next, "hafta") -> {
                    val f = if (last) range(today.minusDays(13), today.minusDays(7)) else range(today.minusDays(6), today)
                    return Match(2, f, "$t hafta")
                }
                word(next, "ay") -> {
                    val m = if (last) today.minusMonths(1) else today
                    return Match(2, range(m.withDayOfMonth(1), m.withDayOfMonth(m.lengthOfMonth())), "$t ay")
                }
                word(next, "yıl") || word(next, "sene") -> {
                    val y = if (last) today.year - 1 else today.year
                    return Match(2, range(LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31)), "$t yıl")
                }
                seasonOf(next) != null -> {
                    val s = seasonOf(next)!!
                    val f = if (last) lastSeason(s, today) else seasonRange(s, today.year + (if (s == "kış" && today.monthValue == 12) 1 else 0))
                    return Match(2, f, "$t $s")
                }
            }
        }

        seasonOf(t)?.let { s -> return Match(1, DateFilter(months = seasons.getValue(s)), s) }

        monthNames.indexOfFirst { word(t, it) }.takeIf { it >= 0 }?.let { idx ->
            val consumed = if (next != null && word(next, "ay")) 2 else 1
            return Match(consumed, DateFilter(months = setOf(idx + 1)), monthNames[idx])
        }

        yearRegex.matchEntire(t)?.let { m ->
            if (!SuffixMatcher.isSuffixChain(m.groupValues[2])) return null
            val y = m.groupValues[1].toInt()
            val consumed = if (next != null && (word(next, "yıl") || word(next, "sene"))) 2 else 1
            return Match(consumed, range(LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31)), y.toString())
        }
        return null
    }
}
