package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategorySuggesterTest {
    private val own = Category(9101, "Tuning", false, parentId = 8000)
    private val categories = BuiltInCategories.all + own
    private fun suggest(text: String, vararg before: Triple<String, String, Long>) =
        CategorySuggester(categories, before.map { (date, name, id) -> UsedCategory(name, id, day(date)) }).suggest(text)

    private fun names(text: String) = suggest(text).map { it.category.name }
    private fun only(text: String): String = names(text).single()

    @Test
    fun `numery kategorii są zgodne z podziałem właściciela`() {
        val main = BuiltInCategories.all.filter { it.parentId == null }
        assertEquals(
            listOf(
                1000L to "Paliwo i ładowanie", 2000L to "Zakup i finansowanie", 3000L to "Ubezpieczenie i formalności", 4000L to "Serwis i naprawy",
                5000L to "Opony i koła", 6000L to "Eksploatacja i czystość", 7000L to "Parkingi i opłaty drogowe", 8000L to "Akcesoria i wyposażenie", 9000L to "Inne",
            ),
            main.map { it.id to it.name },
        )
        assertEquals("numery się nie powtarzają", BuiltInCategories.all.size, BuiltInCategories.all.map { it.id }.toSet().size)
        assertTrue(BuiltInCategories.all.filter { it.parentId != null }.all { it.id / 1000 * 1000 == it.parentId })
        assertEquals(8000L, mainId(9101, categories))
        assertEquals(5000L, mainId(5000, categories))
    }

    @Test
    fun `każda podkategoria podpowiada się po własnej nazwie`() {
        for (category in categories.filter { it.parentId != null && (it.parentId != 1000L || it.id == 1004L) }) assertTrue("${category.name}: ${names(category.name)}", category.name in names(category.name))
    }

    @Test
    fun `rzeczy z tabeli właściciela trafiają do właściwych kategorii`() {
        val expected = mapOf(
            "raty kredytu" to 2000L, "rata leasingu" to 2000L, "prowizja" to 2000L, "PCC" to 2000L, "wpłata własna" to 2000L, "cena auta" to 2000L,
            "OC" to 3000L, "AC" to 3000L, "assistance" to 3000L, "NNW" to 3000L, "badanie techniczne" to 3000L, "rejestracja" to 3000L, "tablice" to 3000L,
            "przegląd okresowy" to 4000L, "wymiana oleju" to 4000L, "filtry" to 4000L, "klocki" to 4000L, "akumulator" to 4000L, "naprawa" to 4000L, "diagnostyka" to 4000L,
            "zakup opon" to 5000L, "felgi" to 5000L, "wymiana sezonowa" to 5000L, "wyważanie" to 5000L, "przechowywanie opon" to 5000L, "łatanie opony" to 5000L,
            "płyn do spryskiwaczy" to 6000L, "AdBlue" to 6000L, "wycieraczki" to 6000L, "żarówki" to 6000L, "myjnia" to 6000L, "kosmetyki" to 6000L,
            "parking" to 7000L, "abonament parkingowy" to 7000L, "autostrada" to 7000L, "winieta" to 7000L, "prom" to 7000L, "mandat" to 7000L,
            "dywaniki" to 8000L, "uchwyt na telefon" to 8000L, "bagażnik" to 8000L, "fotelik" to 8000L, "kamera" to 8000L,
        )
        for ((text, main) in expected) assertEquals(text, setOf(main), suggest(text).map { it.main.id }.toSet())
    }

    @Test
    fun `wielkość liter, brak polskich znaków, odmiana i ucięte słowo nie przeszkadzają`() {
        for (text in listOf("klocki", "KLOCKI", "kloc", "klocków hamulcowych", " Klocki ")) assertEquals(text, "Klocki i hamulce", only(text))
        assertEquals("Płyn do spryskiwaczy", only("plyn do spryskiwaczy"))
        assertEquals("Płyn do spryskiwaczy", only("płyn do spr"))
        assertEquals("Łatanie", only("latanie"))
    }

    @Test
    fun `przegląd ma dwa znaczenia i oba są wyjaśnione`() {
        assertEquals(
            listOf("Przegląd serwisowy" to "Okresowy, u mechanika", "Badanie techniczne" to "Obowiązkowe, na stacji kontroli pojazdów"),
            suggest("przegląd").map { it.category.name to it.hint },
        )
        assertEquals("Badanie techniczne", only("przegląd techniczny"))
        assertEquals("Przegląd serwisowy", only("przegląd okresowy"))
        assertEquals("gdy jest jedna propozycja, wyjaśnienie jest zbędne", null, suggest("przegląd okresowy").single().hint)
    }

    @Test
    fun `więcej pasujących słów wygrywa`() {
        assertEquals(listOf("Zakup opon", "Wymiana sezonowa"), names("opony"))
        assertEquals("Wymiana sezonowa", only("wymiana opon"))
        assertEquals("Zakup opon", only("nowe opony"))
        assertEquals("ważniejsze jest pierwsze słowo", listOf("Filtry", "Wymiana oleju"), names("filtr oleju"))
        assertEquals(listOf("Wymiana oleju", "Filtry"), names("olej i filtr"))
        assertEquals("Klocki i hamulce", only("płyn hamulcowy"))
        assertEquals("Dywaniki", only("mata w bagażniku"))
        assertEquals("Ubezpieczenie", only("OC/AC"))
    }

    @Test
    fun `opis zostaje tylko wtedy, gdy mówi coś więcej`() {
        assertEquals(null, suggest("klocki").single().description)
        assertEquals("Klocki Bosch, przód", suggest(" Klocki Bosch, przód ").single().description)
        for (text in listOf("sprzęgło", "gaśnica", "płyn chłodniczy", "filtr kabinowy", "wymiana opon")) assertEquals(text, suggest(text).first().description)
        for (text in listOf("filtry", "olej", "wymiana oleju", "myjnia", "ubezpieczenie")) assertEquals(text, null, suggest(text).first().description)
    }

    @Test
    fun `to, co już wpisywano, ma pierwszeństwo`() {
        val before = arrayOf(Triple("11-02", "Relingi dachowe", 9101L), Triple("10-01", "Relingi dachowe", 8003L), Triple("11-05", "Relingi dachowe", 9101L))
        val first = suggest("reling", *before).first()
        assertEquals("Tuning" to "Relingi dachowe", first.category.name to first.description)
        assertEquals("dawny opis jest pokazany, bo zastąpi wpisany tekst", true, first.remembered)
        assertEquals("ta sama kategoria nie powtarza się", 2, suggest("reling", *before).size)
    }

    @Test
    fun `paliwa nie proponuje, bo od niego są tankowania`() {
        for (text in listOf("paliwo", "benzyna", "LPG", "tankowanie")) assertEquals(text, emptyList<Suggestion>(), suggest(text))
        assertEquals("Naprawa", only("pompa paliwa"))
        assertEquals("ładowania nie da się wpisać jako tankowanie", "Prąd", only("ładowanie"))
    }

    @Test
    fun `zakres ubezpieczenia i mniej oczywiste nazwy`() {
        fun scope(text: String) = suggest(text).single().run { category.name to description }
        assertEquals("Ubezpieczenie" to "OC", scope("polisa OC"))
        assertEquals("Ubezpieczenie" to "AC", scope("ubezpieczenie AC"))
        assertEquals("Ubezpieczenie" to "OC, AC", scope("OC i AC"))
        assertEquals("Ubezpieczenie" to "Assistance", scope("assistance"))
        assertEquals("Ubezpieczenie" to "NNW", scope("nnw"))
        assertEquals("Ubezpieczenie" to "OC, AC; OC AC w PZU", scope("OC AC w PZU"))
        assertEquals("Ubezpieczenie" to null, scope("ubezpieczenie"))
        assertEquals("Ubezpieczenie" to "AC", scope("polisa autocasco"))
        assertEquals("słowo, które coś mówi, nie ginie", "Ubezpieczenie" to "Assistance; Holowanie", scope("Holowanie"))
        val before = suggest("PZU", Triple("11-02", "OC, AC; PZU Pomoc", BuiltInCategories.POLICY)).first()
        assertEquals("po nazwie firmy z dopisku", "Ubezpieczenie" to "OC, AC; PZU Pomoc", before.category.name to before.description)
        assertEquals("AdBlue", only("ad blue"))
        assertEquals("Naprawa", only("pasek klinowy"))
        assertEquals("Akcesoria i wyposażenie", only("hak holowniczy"))
        assertEquals(listOf("Zakup opon", "Wymiana sezonowa"), names("zimówki"))
        assertEquals("Cena auta", only("zakup auta"))
        assertEquals("Inne", only("promocja"))
        assertEquals("Zakup opon", names("opony Matador").first())
    }

    @Test
    fun `nieznane trafia do Inne, a za krótki tekst nie zgaduje`() {
        val other = suggest("Chryzantema").single()
        assertEquals(9000L to "Chryzantema", other.category.id to other.description)
        assertEquals(emptyList<Suggestion>(), suggest("k"))
        assertEquals(emptyList<Suggestion>(), suggest("  "))
        assertEquals("własna podkategoria", "Tuning", only("tuning silnika"))
    }
}
