package pl.autobudzet.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.robolectric.RuntimeEnvironment
import pl.autobudzet.app.ui.theme.AppTheme
import pl.autobudzet.core.Category
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Service
import pl.autobudzet.core.ServiceItem
import java.time.LocalDate

/** Rozmiar ekranu Galaxy A41. */
const val A41 = "w411dp-h914dp-420dpi"

val today: LocalDate = LocalDate.of(2026, 12, 23)

val categories = listOf("OC/AC", "Parking", "Myjnia", "Autostrady", "Mandaty", "Opony", "Przegląd", "Inne")
    .mapIndexed { i, name -> Category(i + 1L, name, true) }

fun refuel(id: Long, date: LocalDate, km: Int, ml: Long, gr: Long, milli: Long) =
    Refuel(id, 1, date, km, gr, milli, ml, FuelType.BENZYNA, "Przy obwodnicy", full = true, missedPrevious = false)

/** Te same zmyślone wpisy co w makietach. */
val sampleEntries: List<Entry> = listOf(
    refuel(1, LocalDate.of(2026, 10, 22), 82489, 40000, 24760, 6190),
    Expense(2, 1, LocalDate.of(2026, 10, 27), null, 89000, 1, null),
    refuel(3, LocalDate.of(2026, 11, 8), 83056, 40200, 24884, 6190),
    Expense(4, 1, LocalDate.of(2026, 11, 17), null, 1200, 2, null),
    refuel(5, LocalDate.of(2026, 11, 29), 83681, 42600, 26156, 6140),
    Service(6, 1, LocalDate.of(2026, 12, 3), 83790, null, listOf(ServiceItem("Olej", 26900), ServiceItem("Filtr", 4030))),
    Expense(7, 1, LocalDate.of(2026, 12, 14), null, 3500, 3, null),
    refuel(8, LocalDate.of(2026, 12, 21), 84320, 44100, 26813, 6080),
)

fun ComposeContentTestRule.show(dark: Boolean = false, fontScale: Float = 1f, content: @Composable () -> Unit) {
    RuntimeEnvironment.setFontScale(fontScale)
    setContent { AppTheme(dark, content) }
}

fun ComposeContentTestRule.photo(name: String) = onRoot().captureRoboImage("build/zrzuty/$name.png")

fun ComposeContentTestRule.countText(text: String): Int = onAllNodesWithText(text).fetchSemanticsNodes().size
