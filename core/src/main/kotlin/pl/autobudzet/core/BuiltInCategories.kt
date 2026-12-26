package pl.autobudzet.core

/**
 * Podział podany przez właściciela. Numery są stałe, bo wskazują na nie wpisy i kopie: kategoria to `n * 1000`,
 * jej podkategorie to kolejne numery. Nowa podkategoria dostaje nowy numer, a numeru usuniętej nie używa się ponownie.
 */
object BuiltInCategories {
    const val FUEL = 1000L
    const val PURCHASE = 2000L
    const val INSURANCE = 3000L
    const val SERVICE = 4000L
    const val TYRES = 5000L
    const val UPKEEP = 6000L
    const val ROADS = 7000L
    const val ACCESSORIES = 8000L
    const val OTHER = 9000L

    /** Jedyny rodzaj energii, którego nie da się wpisać jako tankowanie. */
    const val ELECTRICITY = 1004L
    const val CAR_PRICE = 2001L
    const val OWN_PAYMENT = 2002L
    const val INSTALLMENT = 2003L
    const val COMMISSION = 2004L
    const val PCC = 2005L
    const val INTEREST = 2006L
    /** Zakres polisy jest w opisie, patrz [Policy]. */
    const val POLICY = 3001L
    const val INSPECTION = 3006L
    const val SERVICE_CHECK = 4001L
    const val OIL = 4002L
    const val TIMING_BELT = 4006L
    const val REPAIR = 4007L
    const val TYRE_CHANGE = 5003L
    const val CAR_WASH = 6005L
    const val PARKING = 7001L
    const val MOTORWAY = 7003L
    const val FINE = 7006L

    val all: List<Category> = listOf(
        main(FUEL, "Paliwo i ładowanie", "Benzyna", "Diesel", "LPG", "Prąd"),
        main(PURCHASE, "Zakup i finansowanie", "Cena auta", "Wpłata własna", "Rata", "Prowizja", "PCC", "Odsetki"),
        main(INSURANCE, "Ubezpieczenie i formalności", "Ubezpieczenie", null, null, null, null, "Badanie techniczne", "Rejestracja", "Tablice"),
        main(SERVICE, "Serwis i naprawy", "Przegląd serwisowy", "Wymiana oleju", "Filtry", "Klocki i hamulce", "Akumulator", "Rozrząd", "Naprawa", "Diagnostyka"),
        main(TYRES, "Opony i koła", "Zakup opon", "Felgi", "Wymiana sezonowa", "Wyważanie", "Przechowywanie", "Łatanie"),
        main(UPKEEP, "Eksploatacja i czystość", "Płyn do spryskiwaczy", "AdBlue", "Wycieraczki", "Żarówki", "Myjnia", "Kosmetyki"),
        main(ROADS, "Parkingi i opłaty drogowe", "Parking", "Abonament", "Autostrada", "Winieta", "Prom", "Mandat"),
        main(ACCESSORIES, "Akcesoria i wyposażenie", "Dywaniki", "Uchwyt na telefon", "Bagażnik", "Fotelik", "Kamera"),
        main(OTHER, "Inne"),
    ).flatten()

    fun fuel(type: FuelType): Long = FUEL + 1 + type.ordinal

    /** Puste miejsce to numer podkategorii, której już nie ma; nie dostaje go żadna nowa. */
    private fun main(id: Long, name: String, vararg parts: String?): List<Category> =
        listOf(Category(id, name, true)) + parts.mapIndexedNotNull { i, part -> part?.let { Category(id + 1 + i, it, true, parentId = id) } }
}

/** Kategoria główna podanej kategorii albo podkategorii. */
fun mainId(categoryId: Long, categories: List<Category>): Long =
    categories.find { it.id == categoryId }?.let { it.parentId ?: it.id } ?: BuiltInCategories.OTHER
