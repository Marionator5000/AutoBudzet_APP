package pl.autobudzet.app.report

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.R
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReportChoice
import pl.autobudzet.core.SaleReport
import pl.autobudzet.core.saleReport

/** Zmyślone auto z trzema latami wpisów. */
val soldCar = Car(1, "Moje auto", FuelType.BENZYNA, 42_680, make = "Marka", model = "Model", year = 2019, plate = "XX 00000", vin = "ZMYSLONY0VIN00000", bought = Bought(5_390_000, LocalDate.of(2024, 1, 3)))
val everything = ReportChoice(ids = true, places = true, notes = true)

fun yearsOfEntries(years: Int = 3): List<Entry> {
    val month = listOf(980, 1040, 1180, 1260, 1390, 1310, 1850, 1720, 1240, 1190, 1050, 1110)
    val use = listOf(7.4, 7.3, 7.0, 6.8, 6.6, 6.5, 6.4, 6.5, 6.7, 6.8, 7.0, 7.2)
    var km = 42_680
    val refuels = (0 until years * 24).map { i ->
        val m = i / 2 % 12
        km += month[m] / 2
        val ml = (month[m] / 2 * use[m] * 10).toLong()
        Refuel(i + 1L, 1, LocalDate.of(2024 + i / 24, m + 1, if (i % 2 == 0) 4 else 19), km, ml * 615 / 1000, 6150L + i % 5 * 20, ml, FuelType.BENZYNA, "Róg", full = true, missedPrevious = false)
    }
    fun near(date: LocalDate) = refuels.lastOrNull { it.date <= date }?.odometerKm
    var id = 1000L
    fun work(day: String, place: String?, vararg items: ExpenseItem) = LocalDate.parse(day).let { Expense(id++, 1, it, near(it), items.toList(), place) }
    fun item(category: Long, gr: Long, note: String? = null) = ExpenseItem(category, gr, note)
    val works = (0 until years).flatMap { y ->
        listOf(
            work("${2024 + y}-02-12", "Warsztat przy obwodnicy", item(BuiltInCategories.OIL, 38_000, "5W30"), item(4003, 6_000, "Filtr oleju"), item(4003, 5_000, "Filtr kabinowy")),
            work("${2024 + y}-03-14", null, item(BuiltInCategories.POLICY, 112_000, "OC, AC; PZU")),
            work("${2024 + y}-04-21", null, item(BuiltInCategories.TYRE_CHANGE, 16_000)), work("${2024 + y}-06-11", "Warsztat przy obwodnicy", item(4007, 38_000 + y * 9_000L, "Tuleje wahaczy, geometria i jazda próbna")),
            work("${2024 + y}-08-02", null, item(BuiltInCategories.CAR_WASH, 3_500)), work("${2024 + y}-10-12", "Stacja kontroli", item(BuiltInCategories.INSPECTION, 14_900)), work("${2024 + y}-11-10", null, item(BuiltInCategories.TYRE_CHANGE, 16_000)),
            work("${2024 + y}-07-05", null, item(BuiltInCategories.PARKING, 9_600)),
        )
    }
    return refuels + works + work("2024-01-03", null, item(BuiltInCategories.CAR_PRICE, 5_390_000))
}

val reportDay: LocalDate = LocalDate.of(2026, 12, 30)
val nextTimes = listOf(Reminder(1, 1, "Badanie techniczne", LocalDate.of(2027, 10, 12), null, 12, null), Reminder(2, 1, "Olej i filtr", LocalDate.of(2027, 2, 12), 98_000, 12, 15_000))

fun sampleReport(choice: ReportChoice = ReportChoice(), car: Car = soldCar, entries: List<Entry> = yearsOfEntries()): SaleReport = saleReport(car, entries, BuiltInCategories.all, nextTimes, choice, reportDay)

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReportPagesTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun pages(report: SaleReport) = ReportPages(report, ResourcesCompat.getFont(context, R.font.inter))

    /** Kartka jako obraz, dwa razy większa; z [name] zapisuje się do obejrzenia. */
    private fun ReportPages.image(page: Int, name: String? = null): Bitmap = Bitmap.createBitmap(PAGE_WIDTH * 2, PAGE_HEIGHT * 2, Bitmap.Config.ARGB_8888).also { image ->
        draw(page, Canvas(image).apply { drawColor(Color.WHITE); scale(2f, 2f) })
        if (name != null) File("build/zrzuty/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Nic nie wychodzi na margines: poza stopką i treścią kartka jest biała. */
    private fun assertMargins(image: Bitmap, name: String) {
        val side = (56 * PAGE_WIDTH * 2 / 794) - 6
        fun white(xs: IntRange, ys: IntRange) = xs.all { x -> ys.all { y -> image.getPixel(x, y) == Color.WHITE } }
        assertTrue("$name: lewy margines", white(0 until side, 0 until image.height))
        assertTrue("$name: prawy margines", white(image.width - side until image.width, 0 until image.height))
        // Między treścią a stopką zostaje pusty pasek
        val gap = 1050 * PAGE_WIDTH * 2 / 794..1062 * PAGE_WIDTH * 2 / 794
        assertTrue("$name: treść nie wchodzi na stopkę", white(0 until image.width, gap))
    }

    @Test fun `trzy strony jak na makietach`() {
        val pages = pages(sampleReport())
        assertEquals(3, pages.count)
        repeat(pages.count) { assertMargins(pages.image(it, "raport-${it + 1}"), "strona ${it + 1}") }
    }

    @Test fun `ze wszystkim, z długą historią i długimi opisami mieści się na kartkach`() {
        val long = yearsOfEntries(8).map { entry -> if (entry is Expense && entry.items.size == 3) entry.copy(place = "Bardzo długa nazwa warsztatu samochodowego z ulicą i numerem, żeby na pewno się zawinęła, Miasto") else entry }
        val car = soldCar.copy(make = "Marka", model = "Model z bardzo długą nazwą wersji wyposażenia, pakietem zimowym i dopiskiem")
        val report = saleReport(car, long, BuiltInCategories.all, nextTimes, everything, LocalDate.of(2031, 12, 30))
        val pages = pages(report)
        assertEquals("lista prac zaczyna się tam, gdzie skończyło się podsumowanie, więc żadna kartka nie jest prawie pusta", 5, pages.count)
        repeat(pages.count) { assertMargins(pages.image(it, "raport-dlugi-${it + 1}"), "długi, strona ${it + 1}") }
    }

    @Test fun `bardzo długa notatka nie zajmuje całej kartki ani nie wchodzi na stopkę`() {
        val huge = yearsOfEntries().map { entry -> if (entry is Expense) entry.copy(items = entry.items.map { it.copy(description = "Długi opis bez końca i spacji${"x".repeat(200)} ".repeat(60)) }) else entry }
        val pages = pages(sampleReport(everything, entries = huge))
        assertTrue("stron: ${pages.count}", pages.count in 5..12)
        repeat(pages.count) { assertMargins(pages.image(it), "długa notatka, strona ${it + 1}") }
    }

    @Test fun `cały raport używa najwyżej trzech krojów, bo każdy zwiększa plik`() {
        val used = mutableSetOf<android.graphics.Typeface?>()
        val image = Bitmap.createBitmap(PAGE_WIDTH, PAGE_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = object : Canvas(image) {
            override fun drawText(text: String, x: Float, y: Float, paint: android.graphics.Paint) { used += paint.typeface }
        }
        pages(sampleReport(everything)).let { pages -> repeat(pages.count) { pages.draw(it, canvas) } }
        assertTrue("kroje: ${used.size}", used.size in 1..3)
    }

    @Test fun `prawie puste auto daje jedną stronę`() {
        val empty = pages(saleReport(soldCar.copy(make = null, model = null, bought = null), emptyList(), BuiltInCategories.all, emptyList(), everything, reportDay))
        assertEquals(1, empty.count)
        assertMargins(empty.image(0, "raport-pusty"), "pusty")
        val one = pages(sampleReport(entries = yearsOfEntries().take(1)))
        repeat(one.count) { assertMargins(one.image(it), "jedno tankowanie") }
        val nothing = pages(sampleReport(ReportChoice(works = false, costs = false, fuel = false, amounts = false)))
        assertEquals("sama pierwsza strona", 1, nothing.count)
    }

    @Test fun `nazwa pliku mówi, co to jest, i nie ma znaków, których nie przyjmie komputer`() {
        assertEquals("Historia auta – Marka Model, 2019 – 30.12.2026.pdf", reportName(sampleReport()))
        assertEquals("Historia auta – A B C – 30.12.2026.pdf", reportName(sampleReport().copy(title = "A/B:\\C*?")))
        assertTrue(reportName(sampleReport().copy(title = "x".repeat(300))).length < 100)
    }
}
