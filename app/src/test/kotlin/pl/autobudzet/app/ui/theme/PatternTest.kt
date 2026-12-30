package pl.autobudzet.app.ui.theme

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pilnuje wzorca wyglądu w kodzie ekranów, żeby nowe nie dokładały własnych rozmiarów i kolorów. */
class PatternTest {
    private val screens = File("src/main/kotlin/pl/autobudzet/app/ui").walk().filter { it.extension == "kt" }.toList()

    private fun outside(pattern: Regex, allowed: Set<String>, files: List<File> = screens, short: (String) -> String = { it }): List<String> {
        assertTrue("nie ma czego sprawdzać", files.size > 10)
        return files.flatMap { file -> pattern.findAll(file.readText()).map { short(it.groupValues[1]) }.filter { it !in allowed }.map { "${file.name}: $it" } }
    }

    @Test fun `tekst ma jeden z ośmiu rozmiarów`() {
        assertEquals(emptyList<String>(), outside(Regex("""fontSize = ([0-9.]+)\.sp"""), setOf("52", "26", "22", "18", "17", "15", "13")))
        assertEquals(emptyList<String>(), outside(Regex("""BigNumber\([^\n]*size = (\d+)\)"""), setOf("52", "36", "26")))
    }

    @Test fun `ten sam rozmiar ma zawsze ten sam odstęp między wierszami, a dłuższy tekst trochę większy`() {
        assertEquals(emptyList<String>(), outside(Regex("""fontSize = ([0-9.]+\.sp,\s*lineHeight = [0-9.]+)\.sp"""), setOf("26/30", "22/26", "18/23", "17/21", "17/23", "15/20", "13/17")) { it.replace(Regex("""\.sp,\s*lineHeight = """), "/") })
    }

    @Test fun `przycisk ma 62 albo 48 dp, a kolory są tylko we wzorcu`() {
        assertEquals(emptyList<String>(), outside(Regex("""PillButton\([^\n]*minHeight = (\d+)\.dp"""), setOf("62", "48")))
        assertEquals(emptyList<String>(), outside(Regex("""(Color\(0x[0-9A-F]+\))"""), emptySet(), screens.filter { it.parentFile.name != "theme" && it.name != "StatsParts.kt" }))
    }
}
