package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class ImportPlanTest {
    private val categories = BuiltInCategories.all + Category(9001, "Dywaniki", false, parentId = 9000)
    private val washPath = CategoryPath("Eksploatacja i czystość", "Myjnia")

    private fun row(entry: Expense, vararg paths: CategoryPath) = CsvRow(entry.copy(items = entry.items.map { it.copy(categoryId = 0) }), paths.toList())
    private fun wash(time: LocalTime? = null, path: CategoryPath = washPath) = row(expense(0, "11-17", 2200).copy(time = time), path)
    private fun known(id: Long, time: LocalTime? = null, category: Long = BuiltInCategories.CAR_WASH) = expense(id, "11-17", 2200, category = category).copy(time = time)
    private fun plan(rows: List<CsvRow>, vararg existing: Entry) = planImport(rows, existing.toList(), categories)
    private fun ImportPlan.counts() = Triple(add.size, skipped.size, similar.size)

    @Test
    fun `pomija wpis o tym samym rodzaju, dacie, kwocie i przebiegu`() {
        val fuel = CsvRow(refuel(0, "11-08", 83056))
        val plan = plan(listOf(fuel, wash(path = CategoryPath("EKSPLOATACJA I CZYSTOŚĆ", "myjnia"))), refuel(7, "11-08", 83056), known(8))
        assertEquals(Triple(0, 2, 0), plan.counts())
        assertEquals(BuiltInCategories.CAR_WASH, (plan.skipped[1] as Expense).items.single().categoryId)
    }

    @Test
    fun `taki sam wpis w innym aucie nie jest powtórzeniem ani podobnym`() {
        assertEquals(Triple(1, 0, 0), plan(listOf(wash()), known(8).copy(carId = 2)).counts())
    }

    @Test
    fun `dwa jednakowe wiersze w pliku to dwa wpisy, dopóki aplikacja ich nie ma`() {
        val rows = listOf(wash(), wash())
        assertEquals(Triple(2, 0, 0), plan(rows).counts())
        assertEquals(Triple(1, 1, 0), plan(rows, known(1)).counts())
        assertEquals(Triple(0, 2, 0), plan(rows, known(1), known(2)).counts())
    }

    @Test
    fun `ta sama kwota i dzień, ale inny przebieg lub wyraźnie inna kategoria, to wpis do sprawdzenia`() {
        assertEquals(Triple(1, 0, 1), plan(listOf(row(expense(0, "11-17", 2200, km = 83100), washPath)), known(8)).counts())
        assertEquals(Triple(1, 0, 1), plan(listOf(wash()), known(8, category = BuiltInCategories.PARKING)).counts())
    }

    @Test
    fun `dokładniejsza kategoria wybrana po imporcie nie powoduje powtórzenia`() {
        fun again(path: CategoryPath, now: Long) = plan(listOf(wash(path = path)), known(8, category = now)).counts()
        assertEquals("Opony → Zakup opon", Triple(0, 1, 0), again(CategoryPath("Opony", null), 5001))
        assertEquals("Inne → Tablice", Triple(0, 1, 0), again(CategoryPath("Inne", null), 3008))
        assertEquals("własna Dywaniki → wbudowana", Triple(0, 1, 0), again(CategoryPath("Dywaniki", null), 8001))
        assertEquals("serwis → Wymiana sezonowa", Triple(0, 1, 0), again(CategoryPath("Serwis i naprawy", null), 5003))
    }

    @Test
    fun `dwa różne wydatki o tej samej kwocie nie zamieniają się miejscami`() {
        fun file(name: String, description: String) = row(expense(0, "11-17", 1000, description = description), CategoryPath(name, null))
        val coffee = expense(8, "11-17", 1000, category = BuiltInCategories.OTHER, description = "Kawa")
        val both = plan(listOf(file("Parking", "Lotnisko"), file("Inne", "Kawa")), coffee)
        assertEquals(listOf("Lotnisko") to listOf("Kawa"), both.add.map { (it as Expense).items.single().description } to both.skipped.map { (it as Expense).items.single().description })
        assertEquals("inny opis to inny wydatek, ale do sprawdzenia", Triple(1, 0, 1), plan(listOf(file("Parking", "Lotnisko")), coffee).counts())
        assertEquals("opis rozszerzony o dawną kategorię to ten sam", Triple(0, 1, 0), plan(listOf(file("Inne", "Kawa")), expense(8, "11-17", 1000, category = 8000, description = "Termos, kawa")).counts())
    }

    @Test
    fun `dawne nazwy trafiają do nowych kategorii, a nieznane do nowej podkategorii w Inne`() {
        val names = listOf("OC/AC", "Parking", "Myjnia", "Autostrady", "Mandaty", "Opony", "Przegląd", "Inne", "dywaniki", "Narty", "narty")
        val plan = plan(names.mapIndexed { i, name -> row(expense(0, "11-0${i % 9 + 1}", 100L + i), CategoryPath(name, null)) })
        val ids = plan.add.map { (it as Expense).items.single().categoryId }
        assertEquals("wbudowane „Dywaniki” są przed własnymi", listOf(3001L, 7001L, 6005L, 7003L, 7006L, 5000L, 3006L, 9000L, 8001L), ids.take(9))
        assertEquals(listOf(Category(-1, "Narty", false, parentId = 9000)), plan.newCategories)
        assertEquals(listOf(-1L, -1L), ids.takeLast(2))
    }

    @Test
    fun `plik sprzed jednego ubezpieczenia trafia do niego z zakresem, a nowy plik bez zmian`() {
        fun item(sub: String?, description: String?, main: String = "Ubezpieczenie i formalności") =
            (plan(listOf(CsvRow(expense(0, "11-17", 5000, category = 0, description = description), listOf(CategoryPath(main, sub))))).add.single() as Expense).items.single().let { it.categoryId to it.description }
        assertEquals(3001L to "OC, AC", item("OC i AC", null))
        assertEquals(3001L to "NNW; PZU", item("nnw", "PZU"))
        assertEquals(3001L to "OC, AC", item(null, null, main = "OC/AC"))
        assertEquals(3001L to "OC, Assistance; PZU", item("Ubezpieczenie", "OC, Assistance; PZU"))
        assertEquals("jednopoziomowy plik", listOf(3001L to "OC", 3001L to "Assistance"), listOf(item(null, null, main = "OC"), item(null, null, main = "assistance")))
        assertEquals("zakresu nikt nie podał", 3001L to null, item("Ubezpieczenie", null))
        val before = plan(listOf(CsvRow(expense(0, "11-17", 5000, category = 0), listOf(CategoryPath("Ubezpieczenie i formalności", "OC")))), expense(8, "11-17", 5000, category = 3001, description = "OC"))
        assertEquals("ten sam wpis po obu stronach zmiany", Triple(0, 1, 0), before.counts())
        val old = CsvRow(expense(0, "11-17", 5000, category = 0, description = "PZU"), listOf(CategoryPath("Ubezpieczenie i formalności", "OC")))
        assertEquals("zakres uzupełniony po imporcie", Triple(0, 1, 0), plan(listOf(old), expense(8, "11-17", 5000, category = 3001, description = "OC, Assistance; PZU")).counts())
        assertEquals("inna firma to inny wpis", Triple(1, 0, 1), plan(listOf(old), expense(8, "11-17", 5000, category = 3001, description = "OC; Warta")).counts())
    }

    @Test
    fun `własna podkategoria powstaje w swojej kategorii`() {
        val plan = plan(listOf(wash(path = CategoryPath("Akcesoria i wyposażenie", "Narty"))))
        assertEquals(listOf(Category(-1, "Narty", false, parentId = 8000)), plan.newCategories)
        assertEquals("pominięty wiersz nie zakłada kategorii", emptyList<Category>(), plan(listOf(wash(path = CategoryPath("Narty", null))), known(8)).newCategories)
    }

    @Test
    fun `inny dzień, kwota albo rodzaj to zwykły nowy wpis`() {
        val rows = listOf(wash(), CsvRow(refuel(0, "11-19", 83100, amount = 2200)))
        assertEquals(Triple(2, 0, 0), plan(rows, expense(8, "11-18", 2200), expense(9, "11-17", 2201), expense(10, "11-19", 2200)).counts())
    }

    private val six = LocalTime.of(18, 0)
    private val eight = LocalTime.of(20, 0)

    @Test
    fun `wpis bez godziny dostaje ją z pliku, zamiast się powtórzyć`() {
        assertEquals(mapOf(8L to six), plan(listOf(wash(six)), known(8)).times)
        assertEquals(Triple(0, 1, 0), plan(listOf(wash(six)), known(8)).counts())
        assertEquals("własnej godziny nie nadpisuje", emptyMap<Long, LocalTime>(), plan(listOf(wash()), known(8, six)).times)
        assertEquals(emptyMap<Long, LocalTime>(), plan(listOf(wash(six)), known(8, six)).times)
    }

    @Test
    fun `ta sama kwota o innej godzinie to drugi wpis`() {
        val plan = plan(listOf(wash(eight), wash(six)), known(8, six))
        assertEquals(listOf(eight) to listOf(six), plan.add.map { it.time } to plan.skipped.map { it.time })
        assertEquals("dokładna godzina ma pierwszeństwo", mapOf(7L to eight), plan(listOf(wash(six), wash(eight)), known(7), known(8, six)).times)
    }
}
