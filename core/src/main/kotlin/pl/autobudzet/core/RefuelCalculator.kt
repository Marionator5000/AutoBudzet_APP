package pl.autobudzet.core

import kotlin.math.abs

enum class RefuelField { PRICE, AMOUNT, VOLUME }

/** [computed] mówi, którą wartość policzyła aplikacja; pozostałe są dokładnie takie, jak wpisał użytkownik. */
data class RefuelValues(val priceMilli: Long?, val amountGr: Long?, val volumeMl: Long?, val computed: RefuelField?)

object RefuelCalculator {
    private const val ROUNDING_GR = 5

    /** Większe liczby to pomyłka, a ich iloczyn nie mieści się w pamięci i wychodziła kwota ujemna. W tysięcznych: milion złotych za litr albo milion litrów. */
    const val LARGEST = 1_000_000_000L

    /** Cena litra, przy której nie trzeba pytać: od 1 do 20 zł. */
    val USUAL_PRICES = 1_000L..20_000L

    /** Liczy brakującą wartość z dwóch podanych. Trzech podanych nie zmienia, nawet gdy do siebie nie pasują. */
    fun complete(values: RefuelValues): RefuelValues {
        val given = RefuelField.entries.filter { values[it] != null }
        if (given.size != 2) return values.copy(computed = null)
        val target = RefuelField.entries.first { it !in given }
        if (given.any { values[it] == 0L || values[it]!! > LARGEST }) return values.copy(computed = null)
        val price = values.priceMilli ?: 0
        val amount = values.amountGr ?: 0
        val volume = values.volumeMl ?: 0
        return when (target) {
            // Litry i cena mają na paragonie dwa miejsca po przecinku, stąd zaokrąglenie do 10
            RefuelField.VOLUME -> values.copy(volumeMl = divide(amount * 1000, price) * 10, computed = target)
            RefuelField.PRICE -> values.copy(priceMilli = divide(amount * 1000, volume) * 10, computed = target)
            RefuelField.AMOUNT -> values.copy(amountGr = divide(price * volume, 10_000), computed = target)
        }
    }

    /** Kwota wynikająca z ceny i litrów, jeśli wpisana różni się od niej bardziej niż o zaokrąglenia, np. przez rabat. */
    fun differentAmount(priceMilli: Long, amountGr: Long, volumeMl: Long): Long? =
        divide(priceMilli * volumeMl, 10_000).takeIf { abs(it - amountGr) > ROUNDING_GR }

    private operator fun RefuelValues.get(field: RefuelField) = when (field) {
        RefuelField.PRICE -> priceMilli
        RefuelField.AMOUNT -> amountGr
        RefuelField.VOLUME -> volumeMl
    }

    private fun divide(a: Long, b: Long): Long = (a + b / 2) / b
}
