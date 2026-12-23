package pl.autobudzet.core

/** „1 wpis”, „2 wpisy”, „5 wpisów”, „22 wpisy”. */
fun plural(n: Int, one: String, few: String, many: String): String = "$n " + when {
    n == 1 -> one
    n % 10 in 2..4 && n % 100 !in 12..14 -> few
    else -> many
}
