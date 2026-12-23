package pl.autobudzet.core

/** Numer wersji: 1 to 0.001, 10 to 0.010, 1000 to 1.000. */
object VersionNumber {
    private val pattern = Regex("""v?(\d+)\.(\d{3})""")

    fun format(code: Int): String = "%d.%03d".format(code / 1000, code % 1000)

    fun parse(text: String): Int? {
        val (whole, thousandths) = pattern.matchEntire(text.trim())?.destructured ?: return null
        return whole.toIntOrNull()?.let { it * 1000 + thousandths.toInt() }
    }
}
