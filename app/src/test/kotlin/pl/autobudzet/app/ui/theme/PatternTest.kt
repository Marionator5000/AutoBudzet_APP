package pl.autobudzet.app.ui.theme

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pilnuje wzorca wyglądu w kodzie ekranów, żeby nowe nie dokładały własnych rozmiarów, wysokości i kolorów. */
class PatternTest {
    private val screens = File("src/main/kotlin/pl/autobudzet/app/ui").walk().filter { it.extension == "kt" }.associate { it.name to it.readText() }
    private val height = Regex("""lineHeight = (?:if \([^)]*\) [0-9.]+\.sp else )?[0-9.]+\.sp""")

    /** Wszystko, co pasuje do [pattern], a nie jest w [allowed] ani na liście wyjątków [but] („plik: wartość”). */
    private fun outside(pattern: Regex, allowed: Set<String>, but: Set<String> = emptySet(), code: (String) -> String = { it }): Set<String> {
        assertTrue("nie ma czego sprawdzać", screens.size > 40)
        val found = screens.flatMap { (name, text) -> pattern.findAll(code(text)).map { name to it.groupValues[1] } }
        assertTrue("wzór niczego nie znajduje", found.isNotEmpty())
        return found.filter { it.second !in allowed }.map { "${it.first}: ${it.second}" }.toSet() - but
    }

    @Test fun `tekst ma jeden z ośmiu rozmiarów`() {
        val sizes = setOf("52", "36", "26", "22", "18", "17", "15", "13")
        // Dolne granice zmniejszania i krok nie są rozmiarami, które się wybiera; największy rozmiar zostaje
        val shrinking = Regex("""StepBased\([^,]*, ([^,]*), [^)]*\)""")
        val found = outside(Regex("""(?<!\d)(\d+(?:\.\d+)?)\.sp"""), sizes + "0", but = setOf("TabScaffold.kt: 11")) { text -> text.replace(height, "").replace(shrinking, "$1") }
        assertEquals(emptySet<String>(), found)
        assertEquals(emptySet<String>(), outside(Regex("""(?:BigNumber|NumberLine|AmountLine|Cell|WithUnit)\((?:[^()]|\([^()]*\))*?\bsize = (\d+)\b"""), sizes))
    }

    @Test fun `ten sam rozmiar ma zawsze ten sam odstęp między wierszami, a dłuższy tekst trochę większy`() {
        val pairs = setOf("26/30", "22/26", "18/23", "17/21", "17/23", "15/20", "13/17")
        val found = screens.flatMap { (name, text) ->
            Regex("""fontSize = ([0-9.]+)\.sp,(?:(?!fontSize|Text\()[\s\S])*?lineHeight = ([0-9.]+)\.sp""").findAll(text).map { "${it.groupValues[1]}/${it.groupValues[2]}" }.filter { it !in pairs }.map { "$name: $it" }
        }
        assertEquals(emptyList<String>(), found)
    }

    @Test fun `przycisk ma 62 albo 48 dp`() {
        // Nad klawiaturą „Zapisz” jest niższy, żeby zostało miejsce na pola
        assertEquals(emptySet<String>(), outside(Regex("""minHeight = (if \([^)]*\) [^,)\n]+|[^,)\n]+)"""), setOf("62.dp", "48.dp"), but = setOf("EntryScaffold.kt: if (typing) 54.dp else 62.dp", "Components.kt: minHeight")))
    }

    @Test fun `kolory są tylko we wzorcu`() {
        val pattern = setOf("Theme.kt", "CategoryLook.kt", "Charts.kt", "StatsParts.kt")
        val found = screens.filterKeys { it !in pattern }.flatMap { (name, text) -> Regex("""Color\(0x\w+\)|(?<!\w)Color\.[A-Z]\w+""").findAll(text).map { "$name: ${it.value}" } }.filter { !it.endsWith("Color.White") }.toSet()
        // Rysunek ikony, który i tak dostaje swój kolor, i cień pod plusem
        assertEquals(emptySet<String>(), found - setOf("Icons.kt: Color.Black", "TabScaffold.kt: Color.Black"))
    }
}
