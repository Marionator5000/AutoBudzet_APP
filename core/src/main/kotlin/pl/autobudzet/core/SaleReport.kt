package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth

/** Co właściciel chce pokazać kupującemu. Ceny zakupu, kredytu i rat nie da się tu wybrać, bo raport nigdy ich nie zawiera. */
data class ReportChoice(
    val works: Boolean = true, val costs: Boolean = true, val fuel: Boolean = true, val amounts: Boolean = true,
    val ids: Boolean = false, val places: Boolean = false, val notes: Boolean = false,
)

/** Liczba z podpisem i jednostką. */
data class ReportFigure(val label: String, val value: String, val unit: String = "")

/** Co zrobiono jednego dnia. [amountGr], [place] i [notes] są puste także wtedy, gdy właściciel nie chce ich pokazać. */
data class ReportWork(val date: LocalDate, val km: Int?, val names: List<String>, val kind: WorkKind, val amountGr: Long?, val place: String?, val notes: String?)

/** Koszty kategorii w kolejnych latach; [perKmGr] jest puste, gdy przejechano za mało. */
data class CostRow(val mainId: Long?, val name: String, val byYearGr: List<Long>, val totalGr: Long, val perKmGr: Long?)

/** [years] to nagłówki kolumn, od najdawniejszego roku. */
data class CostTable(val years: List<String>, val rows: List<CostRow>, val total: CostRow)

/** Spalanie z ostatnich dwunastu miesięcy, w których są dane. */
data class ReportFuel(val period: Period, val points: List<ChartPoint>, val averageMl: Long, val figures: List<ReportFigure>)

/** Raport o aucie dla kupującego. Części, których właściciel nie wybrał albo do których brakuje danych, są puste. */
data class SaleReport(
    val title: String, val subtitle: String, val ids: List<String>, val made: LocalDate, val figures: List<ReportFigure>, val odometer: OdometerHistory?,
    val facts: List<ReportFigure>, val summary: List<ReportFigure>, val works: List<ReportWork>, val costs: CostTable?, val months: List<MonthCost>, val fuel: ReportFuel?,
)

/** Tyle lat mieści się w tabeli obok siebie; wcześniejsze są w jednej kolumnie. */
private const val YEAR_COLUMNS = 4

private const val ENOUGH_KM = 100

/** Terminy, które mówią coś kupującemu. Inne mają nazwy wpisane przez właściciela, a w nich może być wszystko, także rata. */
private val publicReminders = listOf("Badanie techniczne", "Ubezpieczenie", "Olej i filtr", "Olej", "Przegląd serwisowy", "Przegląd techniczny", "Przegląd", "Opony", "Rozrząd").associateBy { it.lowercase() }

/** Dawne wpisy o kredycie bywają pod „Inne” albo własną podkategorią, więc poza „Zakupem i finansowaniem” liczą się też słowa. */
private val financing = Regex("""(?<!\p{L})(?:rat(?:a|ą|ę|y|om|ach|ami|aln\p{L}*)?|kredyt\p{L}*|leasing\p{L}*|odset\p{L}*|pożyczk\p{L}*|prowizj\p{L}*)(?!\p{L})""", RegexOption.IGNORE_CASE)

/** [entries] i [reminders] są tylko tego auta. */
fun saleReport(car: Car, entries: List<Entry>, categories: List<Category>, reminders: List<Reminder>, choice: ReportChoice, today: LocalDate): SaleReport {
    val until = minOf(car.former?.since ?: today, today)
    val past = entries.filter { it.date <= until }
    // Od tego miejsca nie ma już zakupu, kredytu ani rat, więc nie mogą trafić na żadną stronę
    val own = past.mapNotNull { it.withoutPurchase(categories) }
    // Nazw i kwot przy kropkach na wykresie nie widać, więc nie ma ich też w danych raportu
    val odometer = odometerHistory(car, own, categories)?.let { history -> history.copy(events = history.events.map { it.copy(title = "", amountGr = 0) }) }
    val since = car.bought?.date ?: own.minOfOrNull { it.date }
    val whole = own.minOfOrNull { it.date }?.let { Statistics.build(own, categories, Period(it, until), until) }
    val works = if (choice.works) works(own, categories, choice) else emptyList()
    return SaleReport(
        title = listOfNotNull(listOfNotNull(car.make, car.model).filter { it.isNotBlank() }.joinToString(" ").ifEmpty { car.name }, car.year?.toString()).joinToString(", "),
        subtitle = car.fuel.label,
        ids = if (!choice.ids) emptyList() else listOfNotNull(car.plate?.takeIf { it.isNotBlank() }?.let { "Rejestracja $it" }, car.vin?.takeIf { it.isNotBlank() }?.let { "VIN $it" }),
        made = today,
        figures = listOfNotNull(
            ReportFigure("Przebieg", Numbers.km(car.former?.km ?: lastKm(car, own)), "km"),
            // Pierwszy wpis nie musi być z dnia zakupu
            since?.let { ReportFigure(if (car.bought != null) "U właściciela od" else "Wpisy od", monthOf(it)) },
            odometer?.let { ReportFigure(it.readings.first().date.let { first -> if (since != null && YearMonth.from(first) == YearMonth.from(since)) "Przejechane" else "Przejechane od ${monthOf(first)}" }, Numbers.km(it.km), "km") },
            odometer?.perYear?.let { ReportFigure("Średnio na rok", Numbers.km(it), "km") },
        ),
        odometer = odometer,
        facts = if (works.isEmpty()) emptyList() else facts(own, if (car.former == null) reminders else emptyList()),
        summary = listOfNotNull(
            works.takeIf { choice.amounts }?.sumOf { it.amountGr ?: 0 }?.takeIf { it > 0 }?.let { ReportFigure("Prace przy aucie", Numbers.zloty(it), "zł") },
            whole?.mlPer100Km?.takeIf { choice.fuel }?.let { ReportFigure("Średnie spalanie", Numbers.consumption(it), "l/100 km") },
            whole?.grPerKm?.takeIf { choice.costs }?.let { ReportFigure("Koszt kilometra", Numbers.money(it), "zł") },
            whole?.grPerMonth?.takeIf { choice.costs }?.let { ReportFigure("Koszt miesiąca", Numbers.zloty(it), "zł") },
        ),
        works = works,
        costs = whole?.takeIf { choice.costs }?.let { costTable(own, categories, it) },
        months = whole?.takeIf { choice.costs }?.months.orEmpty(),
        fuel = if (choice.fuel) fuel(own, categories, until) else null,
    )
}

/** Z wpisu tylko o zakupie auta albo jego spłacaniu zostaje sam odczyt licznika, bo potwierdza przebieg; bez niego nie zostaje nic. */
private fun Entry.withoutPurchase(categories: List<Category>): Entry? {
    if (this !is Expense) return this
    val names = categories.associateBy { it.id }
    val left = items.filter { item ->
        val words = listOfNotNull(names[item.categoryId]?.name, item.description)
        mainId(item.categoryId, categories) != BuiltInCategories.PURCHASE && (item.workKind(categories) != null || words.none { financing.containsMatchIn(it) })
    }
    return if (left.isEmpty() && odometerKm == null) null else copy(items = left)
}

private fun works(entries: List<Entry>, categories: List<Category>, choice: ReportChoice): List<ReportWork> {
    val names = categories.associateBy { it.id }
    return entries.filterIsInstance<Expense>().sortedWith(entryOrder.reversed()).mapNotNull { entry ->
        val named = entry.items.filter { it.workKind(categories) != null && it.description != ServiceJobs.UNDIVIDED }
            .ifEmpty { entry.items.filter { it.workKind(categories) != null } }.ifEmpty { return@mapNotNull null }
        // Reszta z sumy na fakturze nie jest rzeczą, którą zrobiono, ale do kosztu się liczy
        val work = entry.items.filter { it.workKind(categories) != null || it.description == ServiceJobs.UNDIVIDED }
        val lines = named.map { item ->
            // Bez podkategorii nazwą jest opis właściciela, a on należy do notatek
            val own = item.takeIf { names[it.categoryId]?.parentId == null && it.description != null && ServiceJobs.nameOf(it) == null }
            if (own != null && !choice.notes) (names[item.categoryId]?.name ?: "Praca przy aucie") to null
            else entry.copy(items = listOf(item)).let { History.title(it, names) to it.groups(categories).single().lines.single().note }
        }
        ReportWork(
            entry.date, entry.odometerKm, lines.map { it.first }.distinct(), named.groupBy({ it.workKind(categories)!! }, { it.amountGr }).maxBy { it.value.sum() }.key,
            amountGr = work.sumOf { it.amountGr }.takeIf { choice.amounts && it > 0 },
            place = entry.place?.trim()?.takeIf { choice.places && it.isNotEmpty() },
            notes = lines.mapNotNull { it.second?.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", ").takeIf { choice.notes && it.isNotEmpty() },
        )
    }
}

/** Kiedy ostatnio zrobiono to, o co kupujący pyta najpierw, i kiedy wypada następny raz. */
private fun facts(entries: List<Entry>, reminders: List<Reminder>): List<ReportFigure> {
    val asked = listOf(
        "Ostatni olej" to BuiltInCategories.OIL, "Ostatni przegląd serwisowy" to BuiltInCategories.SERVICE_CHECK, "Ostatnie badanie techniczne" to BuiltInCategories.INSPECTION,
        "Ostatni rozrząd" to BuiltInCategories.TIMING_BELT, "Ostatnia zmiana opon" to BuiltInCategories.TYRE_CHANGE,
    )
    val done = asked.mapNotNull { (label, category) ->
        entries.filterIsInstance<Expense>().filter { entry -> entry.items.any { it.categoryId == category } }.maxWithOrNull(entryOrder)
            ?.let { ReportFigure(label, listOfNotNull(Dates.full(it.date), it.odometerKm?.let { km -> "${Numbers.km(km)} km" }).joinToString(", ")) }
    }
    val next = reminders.mapNotNull { one -> publicReminders[one.name.trim().lowercase()]?.let { name -> ReportFigure("Termin: $name", one.copy(time = null).whenText()) to one.date } }
    return done + next.sortedWith(compareBy(nullsLast()) { it.second }).map { it.first }
}

/** „lis 2025” */
private fun monthOf(date: LocalDate) = "${Dates.monthShort(YearMonth.from(date))} ${date.year}"

private fun costTable(entries: List<Entry>, categories: List<Category>, whole: Stats): CostTable? {
    if (whole.groups.isEmpty()) return null
    val costs = Statistics.costs(entries, categories)
    val all = costs.minOf { it.date.year }..costs.maxOf { it.date.year }
    // Pierwsza kolumna zbiera to, co dawniejsze, gdy lat jest za dużo
    val first = maxOf(all.first, all.last - YEAR_COLUMNS + 1)
    val columns = (first..all.last).toList()
    fun row(mainId: Long?, name: String, of: List<Statistics.Cost>): CostRow {
        val byYear = columns.map { year -> of.sumOf { cost -> if (maxOf(cost.date.year, first) == year) cost.amountGr else 0 } }
        val total = of.sumOf { it.amountGr }
        return CostRow(mainId, name, byYear, total, whole.km?.takeIf { it >= ENOUGH_KM }?.let { (total + it / 2) / it })
    }
    val rows = whole.groups.map { group -> row(group.id, group.name, costs.filter { it.mainId == group.id }) }
    return CostTable(columns.map { if (it == first && first > all.first) "do $it" else "$it" }, rows, row(null, "Razem", costs))
}

private fun fuel(entries: List<Entry>, categories: List<Category>, until: LocalDate): ReportFuel? {
    val period = Period(until.minusYears(1).plusDays(1), until)
    val stats = Statistics.build(entries, categories, period, until)
    val fuel = stats.fuel ?: return null
    val average = stats.mlPer100Km ?: return null
    // Benzyny i gazu nie ma co porównywać ze sobą
    val single = entries.filterIsInstance<Refuel>().filter { it.date in period }.distinctBy { it.fuel }.size == 1
    val values = stats.consumption.map { it.value }
    return ReportFuel(
        period, stats.consumption.sortedBy { it.date }, average,
        listOfNotNull(
            ReportFigure("Tankowania", fuel.count.toString()), ReportFigure("Zatankowane", Numbers.zloty(fuel.volumeMl / 10), "l"),
            ReportFigure("Najlepszy bak", Numbers.consumption(values.min()), "l/100 km").takeIf { single && values.size > 1 }, ReportFigure("Najgorszy bak", Numbers.consumption(values.max()), "l/100 km").takeIf { single && values.size > 1 },
        ),
    )
}
