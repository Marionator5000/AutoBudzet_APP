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

    /** Pozycja na to, co zostaje z sumy, gdy na fakturze nie ma ceny kilku rzeczy. */
    const val UNDIVIDED = "Bez podziału na pozycje"
}
