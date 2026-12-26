package pl.autobudzet.core

/** Część albo praca z faktury. [categoryId] to podkategoria, do której trafia jej koszt. */
data class ServiceJob(val name: String, val categoryId: Long) {
    /** Opis pozycji; pusty, gdy nazwa jest taka sama jak podkategorii. */
    val description: String? = name.takeIf { BuiltInCategories.all.find { it.id == categoryId }?.name != name }
}

/** To, co najczęściej jest na fakturze z warsztatu, do zaznaczenia naraz. */
object ServiceJobs {
    val groups: List<Pair<String, List<ServiceJob>>> = listOf(
        "Części i płyny" to listOf(
            ServiceJob("Olej", BuiltInCategories.OIL), ServiceJob("Filtr oleju", 4003), ServiceJob("Filtr powietrza", 4003), ServiceJob("Filtr kabinowy", 4003), ServiceJob("Klocki", 4004),
            ServiceJob("Tarcze", 4004), ServiceJob("Akumulator", 4005), ServiceJob("Świece", 4007), ServiceJob("Rozrząd", BuiltInCategories.TIMING_BELT), ServiceJob("Płyn hamulcowy", 4004),
            ServiceJob("Wycieraczki", 6003),
        ),
        "Praca" to listOf(
            ServiceJob("Robocizna", BuiltInCategories.SERVICE), ServiceJob("Przegląd serwisowy", BuiltInCategories.SERVICE_CHECK), ServiceJob("Diagnostyka", 4008), ServiceJob("Geometria", 4007),
        ),
        "Opony" to listOf(ServiceJob("Wymiana sezonowa", BuiltInCategories.TYRE_CHANGE), ServiceJob("Wyważanie", 5004)),
    )
    private val names = groups.flatMap { it.second }.filter { it.description != null }.associateBy { it.categoryId to it.name }

    /** Opis, który mówi więcej niż podkategoria: „Filtr oleju” zamiast „Filtry”. */
    fun nameOf(item: ExpenseItem): String? = names[item.categoryId to item.description]?.name

    /** Jak o tych rzeczach się mówi: początki słów bez polskich znaków, od najdłuższych nazw, bo „filtr oleju” to nie olej. */
    private val spoken: List<Pair<List<String>, ServiceJob>> = run {
        val others = mapOf(
            "Olej" to listOf("olej silnik"), "Filtr oleju" to listOf("filtr olej"), "Filtr powietrza" to listOf("filtr powietrz"), "Filtr kabinowy" to listOf("filtr kabin", "filtr przeciwpylk"),
            "Klocki" to listOf("kloc", "kloc hamul"), "Tarcze" to listOf("tarcz", "tarcz hamul"), "Akumulator" to listOf("akumulator"), "Świece" to listOf("swiec", "swiec zaplon"),
            "Rozrząd" to listOf("rozrzad", "pasek rozrzad"), "Płyn hamulcowy" to listOf("plyn hamul"), "Wycieraczki" to listOf("wycieracz"),
            "Robocizna" to listOf("robociz"), "Przegląd serwisowy" to listOf("przeglad", "przeglad serwis"), "Diagnostyka" to listOf("diagnos", "diagnos komputer"), "Geometria" to listOf("geometri", "geometri kol", "zbieznosc"),
            "Wymiana sezonowa" to listOf("wymian opon", "wymian sezon", "wymian kol"), "Wyważanie" to listOf("wywaz", "wywaz kol"),
        )
        groups.flatMap { it.second }.flatMap { job -> (others[job.name].orEmpty() + plainWord(job.name)).map { it.split(' ') to job } }.sortedByDescending { it.first.size }
    }

    /** Praca, od której zaczynają się słowa w miejscu [at], i ile słów to zajmuje. „Miska olejowa” to nie olej. */
    internal fun at(words: List<SpokenWord>, at: Int): Pair<ServiceJob, Int>? = spoken.find { (phrase, job) -> startsWith(words, at, phrase) && !(phrase.size == 1 && job.categoryId == BuiltInCategories.OIL && words[at].plain.startsWith("olejow")) }
        ?.let { (phrase, job) -> job to phrase.size }

    /** Pozycja na to, co zostaje z sumy, gdy na fakturze nie ma ceny kilku rzeczy. */
    const val UNDIVIDED = "Bez podziału na pozycje"
}
