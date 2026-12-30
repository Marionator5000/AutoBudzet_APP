package pl.autobudzet.core

/** Odczyt i zapis liczb po polsku. Wartości są całkowite: grosze, mililitry, tysięczne części złotego za litr. */
object Numbers {
    private val spaces = Regex("""[\s\u00A0\u202F]""")
    private val number = Regex("""(\d*)(?:[.,](\d*))?""")

    /** Zwraca wartość pomnożoną przez 10^[decimals] albo null, gdy to nie jest liczba lub ma za dużo miejsc po przecinku. */
    fun parse(text: String, decimals: Int): Long? {
        val (whole, fraction) = number.matchEntire(text.replace(spaces, ""))?.destructured ?: return null
        if (whole.isEmpty() && fraction.isEmpty()) return null
        if (whole.length > 12 || fraction.length > decimals) return null
        return (whole + fraction.padEnd(decimals, '0')).toLong()
    }

    fun money(gr: Long): String = decimal(gr, 2)

    /** Kwota w pełnych złotych, do opisów na wykresie. */
    fun zloty(gr: Long): String = grouped(Math.floorDiv(gr + 50, 100L))

    fun litres(ml: Long): String = decimal((ml + 5) / 10, 2)

    /** Cena za litr: zwykle dwa miejsca, trzecie tylko wtedy, gdy coś znaczy. */
    fun price(milli: Long): String = if (milli % 10 == 0L) decimal(milli / 10, 2) else decimal(milli, 3)

    fun km(km: Int): String = grouped(km.toLong())

    /** Spalanie w l/100 km z jednym miejscem po przecinku. */
    fun consumption(mlPer100Km: Long): String = decimal((mlPer100Km + 50) / 100, 1)

    private fun decimal(value: Long, places: Int): String {
        var scale = 1L
        repeat(places) { scale *= 10 }
        return if (value < 0) "− " + decimal(-value, places) else grouped(value / scale) + "," + (value % scale).toString().padStart(places, '0')
    }

    private fun grouped(value: Long): String =
        if (value < 0) "− " + grouped(-value) else value.toString().reversed().chunked(3).joinToString(" ").reversed()
}
