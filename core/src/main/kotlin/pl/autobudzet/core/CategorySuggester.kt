package pl.autobudzet.core

import java.text.Normalizer
import java.time.LocalDate

/** Opis i kategoria z wcześniejszego wydatku. */
data class UsedCategory(val description: String, val categoryId: Long, val date: LocalDate)

/**
 * [description] to opis do zapisania; pusty, gdy wpisany tekst mówi tylko tyle, co nazwa kategorii. [hint] jest wtedy, gdy trzeba wybrać.
 * [remembered] znaczy, że opis pochodzi z dawnego wpisu i zastąpi to, co wpisano.
 */
data class Suggestion(val category: Category, val main: Category, val hint: String?, val description: String?, val remembered: Boolean = false)

/** Proponuje kategorię do wpisanego tekstu. Działa bez internetu: z wcześniejszych wpisów i z listy słów. */
class CategorySuggester(categories: List<Category>, used: List<UsedCategory>) {
    private val byId = categories.associateBy { it.id }

    private class Known(val text: String, val words: List<String>, val description: String, val categoryId: Long)

    /** Od najczęściej, a przy remisie najpóźniej używanych. */
    private val known: List<Known> = used.filter { it.categoryId in byId }.groupBy { words(it.description) to it.categoryId }.entries
        .sortedWith(compareByDescending<Map.Entry<*, List<UsedCategory>>> { it.value.size }.thenByDescending { e -> e.value.maxOf { it.date } })
        .flatMap { (key, uses) ->
            val last = uses.maxBy { it.date }.description
            // Ubezpieczenie poznaje też po dopisku, na przykład po nazwie firmy
            val note = if (key.second == BuiltInCategories.POLICY) words(Policy.of(last).note) else emptyList()
            listOf(key.first, note).distinct().map { Known(it.joinToString(" "), it, last, key.second) }
        }
        .filter { it.words.isNotEmpty() }

    private class Phrases(val category: Category, val phrases: List<List<String>>)

    private val dictionary: List<Phrases> = categories.map { category ->
        val name = words(category.name).map { if (it.length <= 4) "$it$" else it }
        // Nazwy własnych podkategorii rozpoznaje po każdym dłuższym słowie, bo nie mają swoich haseł
        val ownWords = if (category.builtIn) emptyList() else name.filter { it.length > 4 }.map(::listOf)
        Phrases(category, listOf(name).filter { it.isNotEmpty() } + ownWords + KEYWORDS[category.id].orEmpty().map { it.split(' ') })
    }

    fun suggest(text: String, limit: Int = 3): List<Suggestion> {
        val typed = words(text)
        if (typed.isEmpty() || typed.all { it.length < 3 && it !in SHORT }) return emptyList()
        val before = known.filter { it.text.startsWith(typed.joinToString(" ")) }.distinctBy { it.categoryId }
        val matching = matching(typed)
        val found = before.map { Found(it.categoryId, it.description, remembered = true) } +
            matching.filter { id -> !isFuel(id) && before.none { it.categoryId == id } }.map { Found(it, text.trim(), remembered = false) }
        // Paliwo wpisuje się jako tankowanie, więc „Inne” też byłoby złą radą
        if (found.isEmpty() && matching.isNotEmpty()) return emptyList()
        val picked = found.ifEmpty { listOf(Found(BuiltInCategories.OTHER, text.trim(), remembered = false)) }.take(limit)
        return picked.mapNotNull { (id, description, remembered) ->
            val category = byId[id] ?: return@mapNotNull null
            val main = category.parentId?.let(byId::get) ?: category
            val adds = remembered || !saysTheSame(description, category)
            val toSave = if (id == BuiltInCategories.POLICY && !remembered) policy(description) else description.takeIf { adds }
            Suggestion(category, main, HINTS[id].takeIf { picked.size > 1 }, toSave, remembered)
        }
    }

    private data class Found(val categoryId: Long, val description: String, val remembered: Boolean)

    private fun isFuel(id: Long) = id != BuiltInCategories.ELECTRICITY && (byId[id]?.parentId ?: id) == BuiltInCategories.FUEL

    /** Kategorie z największą liczbą rozpoznanych słów, a przy remisie z najdłuższym hasłem: „przegląd okresowy” to serwis, a nie badanie techniczne. */
    private fun matching(typed: List<String>): List<Long> {
        val scores = dictionary.map { entry ->
            val covered = entry.phrases.filter { phrase -> phrase.all { stem -> typed.any { fits(it, stem) } } }
                .map { phrase -> typed.filter { word -> phrase.any { fits(word, it) } }.toSet() }
            entry.category to (covered.flatten().toSet().size to (covered.maxOfOrNull { it.size } ?: 0))
        }.filter { it.second.first > 0 }
        val best = scores.map { it.second }.maxWithOrNull(compareBy({ it.first }, { it.second })) ?: return emptyList()
        val top = scores.filter { it.second == best }.map { it.first }
        // Sama kategoria główna nic nie wnosi, gdy pasuje też jej podkategoria
        return top.filter { category -> top.none { it.parentId == category.id } }
            .sortedByDescending { category -> words(category.name).any { fits(typed.first(), it.take(STEM)) } }.map { it.id }
    }

    companion object {
        /** „polisa OC PZU” na „OC; polisa OC PZU”, a samo „polisa OC” na „OC”. */
        fun policy(text: String): String? {
            val typed = words(text)
            val covers = COVERS.filterValues { stems -> stems.any { stem -> typed.any { fits(it, stem) } } }.keys
            return Policy(covers, if (typed.all { word -> PLAIN.any { fits(word, it) } }) "" else text).text
        }

        /** Czy każde słowo tekstu jest już w nazwie kategorii. */
        fun saysTheSame(text: String, category: Category): Boolean =
            words(text).all { word -> words(category.name).any { name -> fits(word, name.take(STEM)) || word == name } }

        /** Tyle liter nazwy wystarcza, żeby odmiana słowa pasowała: „filtr” i „Filtry”. */
        private const val STEM = 4
        private val SHORT = setOf("oc", "ac")
        private val STOP = setOf("i", "w", "z", "do", "na", "za", "od", "o", "u", "dla", "po", "the")

        private fun words(text: String): List<String> =
            Normalizer.normalize(text.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).split(Regex("[^a-z0-9\\p{M}]+"))
                .map { it.replace(Regex("\\p{M}"), "") }.filter { it.isNotEmpty() && it !in STOP }

        /** Hasło to początek słowa, więc pasuje do odmiany; niedopisane słowo też pasuje od trzech liter. „$” oznacza dokładnie to słowo. */
        private fun fits(word: String, stem: String): Boolean = when {
            stem.endsWith('$') -> word == stem.dropLast(1)
            stem.length <= 3 -> word == stem
            else -> word.startsWith(stem) || word.length >= 3 && stem.startsWith(word)
        }

        private val COVERS = mapOf(Cover.OC to listOf("oc"), Cover.AC to listOf("ac", "autocasc"), Cover.ASSISTANCE to listOf("assistan", "holowan"), Cover.NNW to listOf("nnw"))

        /** Słowa, które nic nie dodają do nazwy i zakresu ubezpieczenia; „holowanie” dodaje. */
        private val PLAIN = listOf("ubezpiecz", "polis", "skladk", "oc", "ac", "autocasc", "assistan", "nnw")

        private val HINTS = mapOf(
            BuiltInCategories.INSPECTION to "Obowiązkowe, na stacji kontroli pojazdów", BuiltInCategories.SERVICE_CHECK to "Okresowy, u mechanika",
            5001L to "Nowe opony", BuiltInCategories.TYRE_CHANGE to "Zmiana z letnich na zimowe albo odwrotnie",
        )

        /** Początki słów bez polskich znaków. Hasło z kilku słów pasuje, gdy są wszystkie. */
        private val KEYWORDS: Map<Long, List<String>> = mapOf(
            1000L to listOf("paliw", "tankowan"), 1001L to listOf("benzyn"), 1002L to listOf("diesel", "ropa"), 1003L to listOf("gaz$"), 1004L to listOf("prad", "ladowanie"),
            2001L to listOf("zakup auta", "kupno auta", "zakup samochod", "kupno samochod", "zaplata auta"),
            2002L to listOf("wklad wlasn", "oplata wstepn", "wplat", "zaliczk"),
            2003L to listOf("rata$", "raty$", "raty$ kredyt", "rata$ kredyt", "raty$ leasing", "rata$ leasing", "kredyt", "leasing"),
            2004L to listOf("prowizj"), 2005L to listOf("pcc", "podatek"),
            BuiltInCategories.POLICY to listOf("ubezpiecz", "polis", "skladk", "oc", "ac", "autocasc", "assistan", "holowan", "nnw"),
            3006L to listOf("przeglad", "przeglad techn", "badani", "badani techn", "stacja kontrol", "skp"),
            3007L to listOf("rejestracj", "dowod", "dowod rejestracyjn", "przerejestr", "wydzial komunikac"), 3008L to listOf("tablic"),
            4000L to listOf("serwis", "mechanik", "warsztat", "robociz"),
            4001L to listOf("przeglad", "przeglad okresow", "przeglad serwisow", "przeglad gwarancyjn", "serwis okresow"),
            4002L to listOf("olej", "wymian olej", "olej filtr", "olej silnikow"), 4003L to listOf("filtr", "filtr olej", "filtr powietrz", "filtr kabinow", "filtr paliw", "olej filtr"),
            4004L to listOf("kloc", "tarcz", "hamul", "kloc hamul", "tarcz hamul", "plyn hamul", "kloc tarcz"),
            4005L to listOf("akumulator", "bateri"), 4006L to listOf("rozrzad", "pasek rozrzad"),
            4007L to listOf(
                "napraw", "sprzegl", "amortyzator", "zawieszen", "lozysk", "tlumik", "alternator", "rozrusznik", "swiece", "klimatyzac", "geometri", "zbieznosc",
                "turbo", "blachar", "lakier", "szyb", "pomp", "pomp paliw", "pasek", "pasek klinow", "uszczelk", "czujnik",
            ),
            4008L to listOf("diagnost", "komputer"),
            5001L to listOf("opon", "nowe opon", "kupno opon", "opon zimow", "opon letni", "opon calorocz", "zimowk", "letnie opon"), 5002L to listOf("felg", "alufelg", "kolpak"),
            5003L to listOf("opon", "wymian opon", "zmian opon", "opon zimow", "opon letni", "zimowk", "wymian zimow", "wymian letni", "wymian opon zimow", "wymian opon letni", "przekladk", "przekladk opon", "wulkaniz", "sezonow"),
            5004L to listOf("wywaz", "wywaz kol"), 5005L to listOf("przechow", "przechow opon", "hotel opon"), 5006L to listOf("latani", "latani opon", "przebit opon", "kapec"),
            6000L to listOf("plyn chlodnicz", "odmraz", "smar"),
            6001L to listOf("plyn", "spryskiwac", "plyn spryskiwac"), 6002L to listOf("adblue", "ad blue"), 6003L to listOf("wycieracz", "pior wycieracz"),
            6004L to listOf("zarow", "zarnik", "bezpiecznik"), 6005L to listOf("myjni", "myci", "sprzatan", "odkurz"),
            6006L to listOf("kosmetyk", "wosk", "szampon", "zapach", "polerow"),
            7001L to listOf("parking", "parkow", "postoj"), 7002L to listOf("abonament", "abonament parking"), 7003L to listOf("autostrad", "bramk", "toll", "etoll", "tunel"),
            7004L to listOf("winiet"), 7005L to listOf("prom$", "promu$", "promem$"), 7006L to listOf("mandat", "fotoradar", "kara$"),
            8000L to listOf("akcesor", "gasnic", "trojkat", "apteczk", "skrobacz", "lancuch", "hak", "hak holownicz"),
            8001L to listOf("dywanik", "mata$", "maty$", "mata$ bagaznik", "maty$ bagaznik"), 8002L to listOf("uchwyt", "telefon", "ladowark"), 8003L to listOf("bagaznik", "box", "boks", "reling"),
            8004L to listOf("fotelik"), 8005L to listOf("kamer", "wideorejestrator"),
        )
    }
}
