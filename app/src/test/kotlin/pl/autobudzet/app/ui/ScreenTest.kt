package pl.autobudzet.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.robolectric.RuntimeEnvironment
import pl.autobudzet.app.ui.theme.AppTheme
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Refuel
import java.time.LocalDate

/** Rozmiar ekranu Galaxy A41. */
const val A41 = "w411dp-h914dp-420dpi"

val today: LocalDate = LocalDate.of(2026, 12, 23)

val categories = BuiltInCategories.all

fun refuel(id: Long, date: LocalDate, km: Int, ml: Long, gr: Long, milli: Long) =
    Refuel(id, 1, date, km, gr, milli, ml, FuelType.BENZYNA, "Przy obwodnicy", full = true, missedPrevious = false)

fun expense(id: Long, date: LocalDate, gr: Long, category: Long, description: String? = null) =
    Expense(id, 1, date, null, listOf(ExpenseItem(category, gr, description)))

/** Te same zmyślone wpisy co w makietach. */
val sampleEntries: List<Entry> = listOf(
    refuel(1, LocalDate.of(2026, 10, 22), 82489, 40000, 24760, 6190),
    expense(2, LocalDate.of(2026, 10, 27), 89000, BuiltInCategories.POLICY),
    refuel(3, LocalDate.of(2026, 11, 8), 83056, 40200, 24884, 6190),
    expense(4, LocalDate.of(2026, 11, 17), 1200, BuiltInCategories.PARKING),
    refuel(5, LocalDate.of(2026, 11, 29), 83681, 42600, 26156, 6140),
    Expense(6, 1, LocalDate.of(2026, 12, 3), 83790, listOf(ExpenseItem(BuiltInCategories.SERVICE, 26900, "Olej"), ExpenseItem(BuiltInCategories.SERVICE, 4030, "Filtr"))),
    expense(7, LocalDate.of(2026, 12, 14), 3500, BuiltInCategories.CAR_WASH),
    refuel(8, LocalDate.of(2026, 12, 21), 84320, 44100, 26813, 6080),
)

fun ComposeContentTestRule.show(fontScale: Float = 1f, content: @Composable () -> Unit) {
    RuntimeEnvironment.setFontScale(fontScale)
    setContent { AppTheme(content) }
}

/** Rama zakładek z autem z makiet. */
fun actions(onCar: (Long) -> Unit = {}, onAddCar: () -> Unit = {}, onTab: (AppTab) -> Unit = {}, onAdd: (QuickAdd) -> Unit = {}) = TabActions(
    CarLines(listOf(CarLine(1, "Moje auto", 84320, "Benzyna, od 22.10.2026"), CarLine(2, "Drugie auto", 152480, "Diesel, od 14.06.2024")), 1),
    onCar, onAddCar, onTab, onAdd,
)

fun ComposeContentTestRule.photo(name: String) = onRoot().captureRoboImage("build/zrzuty/$name.png")

fun ComposeTestRule.countText(text: String): Int = onAllNodesWithText(text).fetchSemanticsNodes().size
