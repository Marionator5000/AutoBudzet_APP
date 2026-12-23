package pl.autobudzet.core

enum class RefuelField { PRICE, AMOUNT, VOLUME }

/** [computed] mówi, którą wartość policzyła aplikacja; pozostałe są dokładnie takie, jak wpisał użytkownik. */
data class RefuelValues(val priceMilli: Long?, val amountGr: Long?, val volumeMl: Long?, val computed: RefuelField?)

object RefuelCalculator {
    /**
     * Liczy brakującą wartość z dwóch podanych. Gdy podane są wszystkie trzy, przelicza edytowaną najdawniej.
     * [editedOrder] to pola w kolejności edycji, ostatnio zmienione na końcu.
     */
    fun complete(values: RefuelValues, editedOrder: List<RefuelField>): RefuelValues {
        val given = RefuelField.entries.filter { values[it] != null }
        val target = when (given.size) {
            2 -> RefuelField.entries.first { it !in given }
            3 -> RefuelField.entries.minBy(editedOrder::lastIndexOf)
            else -> return values.copy(computed = null)
        }
        if (given.any { it != target && values[it] == 0L }) return values.copy(computed = null)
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

    private operator fun RefuelValues.get(field: RefuelField) = when (field) {
        RefuelField.PRICE -> priceMilli
        RefuelField.AMOUNT -> amountGr
        RefuelField.VOLUME -> volumeMl
    }

    private fun divide(a: Long, b: Long): Long = (a + b / 2) / b
}
