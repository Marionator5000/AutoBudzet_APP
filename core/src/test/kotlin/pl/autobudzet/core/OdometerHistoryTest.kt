package pl.autobudzet.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class OdometerHistoryTest {
    private val car = Car(1, "Moje auto", FuelType.BENZYNA, 10_000)
    private fun history(vararg entries: Entry, car: Car = this.car) = odometerHistory(car, entries.toList(), BuiltInCategories.all)

    @Test
    fun `odczyty z wpisów i prace przy aucie`() {
        val history = history(
            refuel(1, "01-01", 10_000), refuel(2, "07-02", 16_000), expense(3, "04-01", 54_000, BuiltInCategories.OIL, km = 13_000), expense(4, "05-01", 14_900, BuiltInCategories.INSPECTION, km = 14_000),
            expense(5, "05-02", 3500, BuiltInCategories.CAR_WASH, km = 14_100), expense(6, "05-03", 16_000, BuiltInCategories.TYRE_CHANGE, km = 14_200), expense(7, "05-04", 90_000, BuiltInCategories.POLICY),
        )!!
        assertEquals(listOf(10_000, 13_000, 14_000, 14_100, 14_200, 16_000), history.readings.map { it.km })
        assertEquals(listOf(WorkKind.SERVICE to 13_000, WorkKind.INSPECTION to 14_000, WorkKind.TYRES to 14_200), history.events.map { it.kind to it.km })
        assertEquals("Wymiana oleju" to 54_000L, history.events[0].let { it.title to it.amountGr })
        assertEquals(Triple(6000, 33, 12_040), Triple(history.km, history.perDay, history.perYear))
    }

    @Test
    fun `praca bez przebiegu dostaje go z sąsiednich odczytów, a poza nimi się nie pokazuje`() {
        val history = history(refuel(1, "03-01", 10_000), refuel(2, "03-11", 11_000), expense(3, "03-06", category = BuiltInCategories.OIL), expense(4, "02-01", category = BuiltInCategories.OIL), expense(5, "04-01", category = BuiltInCategories.OIL))!!
        assertEquals(listOf(Triple(3L, 10_500, false)), history.events.map { Triple(it.entryId, it.km, it.exact) })
        assertEquals("dziesięć dni to za mało na średnią", null to null, history.perDay to history.perYear)
    }

    @Test
    fun `nowy licznik nie odejmuje kilometrów, a faktura z kilkoma rzeczami jest jedną pracą`() {
        val invoice = Expense(3, 1, day("02-01"), 150, listOf(ExpenseItem(BuiltInCategories.TYRE_CHANGE, 16_000), ExpenseItem(4004, 70_000), ExpenseItem(6003, 4000), ExpenseItem(BuiltInCategories.PARKING, 900)))
        val history = history(refuel(1, "01-01", 90_000), refuel(2, "01-20", 90_500), invoice, refuel(4, "03-01", 1150))!!
        assertEquals(500 + 1000, history.km)
        assertEquals(OdometerEvent(3, day("02-01"), 150, true, "Wymiana sezonowa, klocki i hamulce i wycieraczki", 90_000, WorkKind.SERVICE), history.events.single())
    }

    @Test
    fun `bez dwóch różnych odczytów nie ma czego rysować`() {
        assertEquals(null, history())
        assertEquals(null, history(refuel(1, "01-01", 10_000)))
        assertEquals("przebieg podany przy dodawaniu auta też się liczy", 700, history(refuel(1, "03-01", 10_700), car = car.copy(now = Reading(10_000, LocalDate.of(2026, 1, 1))))!!.km)
    }
}
