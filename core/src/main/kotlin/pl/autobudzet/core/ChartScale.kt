package pl.autobudzet.core

private const val MOST_STEPS = 5L

/**
 * Okrągłe, równo rozłożone liczby obok wykresu, od takiej pod [low] do takiej nad [high]. Odstęp to 1, 2 albo 5 z zerami, liczone w [unit]:
 * z jednostką 100 kwoty w groszach dostają pełne złote.
 */
fun chartScale(low: Long, high: Long, unit: Long): List<Long> {
    var step = unit
    var next = 0
    val factors = listOf(2L, 5L, 10L)
    var base = unit
    while (up(high, step) - Math.floorDiv(low, step) > MOST_STEPS) {
        step = base * factors[next]
        if (next == 2) base = step
        next = (next + 1) % 3
    }
    val first = Math.floorDiv(low, step)
    return (first..maxOf(up(high, step), first + 1)).map { it * step }
}

/** Dzielenie z zaokrągleniem w górę; Math.ceilDiv jest dopiero w nowszych Androidach. */
private fun up(value: Long, by: Long): Long = -Math.floorDiv(-value, by)

/** Skala dla pomiarów, które nie zaczynają się od zera; nad najwyższym i pod najniższym zostaje miejsce na opis. */
fun lineScale(values: List<Long>, unit: Long): List<Long> {
    val low = values.min()
    val high = values.max()
    val room = maxOf((high - low) * 15 / 100, unit)
    return chartScale((low - room).coerceAtLeast(0), high + room, unit)
}

/** Kolejność, w jakiej punkty wykresu dostają opis: najwyższy, najniższy, ostatni, a gdy jest ich mało, także reszta. */
fun labelOrder(values: List<Long>): List<Int> {
    if (values.isEmpty()) return emptyList()
    val main = listOf(values.indexOf(values.max()), values.indexOf(values.min()), values.lastIndex)
    return (if (values.size <= 5) main + values.indices else main).distinct()
}
