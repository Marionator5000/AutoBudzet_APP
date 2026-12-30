package pl.autobudzet.core

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class BackupContent(
    val car: Car, val categories: List<Category>, val entries: List<Entry>, val createdAt: Instant, val reminders: List<Reminder> = emptyList(),
    /** Kopia sprzed podziału na dwa poziomy; kategorie zostały przypisane ogólnie i można je doprecyzować. */
    val oldCategories: Boolean = false,
    val loan: Loan? = null,
)

sealed interface ReadResult {
    data class Ok(val content: BackupContent) : ReadResult

    /** Plik z nowszej wersji aplikacji: trzeba ją najpierw zaktualizować. */
    data class TooNew(val appVersion: Int) : ReadResult
    data object Damaged : ReadResult
}

/** Plik kopii: czytelny JSON, niezależny od układu bazy. Zmiana znaczenia pól albo nowy rodzaj danych wymaga nowego numeru
 * [VERSION], żeby starsza aplikacja odmówiła, a nie po cichu coś zgubiła. */
object BackupFormat {
    const val VERSION = 14
    private const val TWO_LEVELS = 4
    private const val ONE_POLICY = 8

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun write(
        car: Car, categories: List<Category>, entries: List<Entry>, appVersion: Int, at: Instant, reminders: List<Reminder> = emptyList(), loan: Loan? = null,
    ): ByteArray {
        val file = FileDto(
            VERSION, appVersion, at.toString(),
            car.run { CarDto(id, name, fuel, startOdometerKm, make, model, year, plate, vin, tankMl, uid, now?.km, now?.date?.toString(), bought?.priceGr, bought?.date?.toString(), former?.since?.toString(), former?.repaying, former?.saleGr, former?.km, worth?.priceGr, worth?.date?.toString()) },
            categories.map { CategoryDto(it.id, it.name, it.builtIn, it.parentId) },
            entries.map(::toDto),
            reminders.map { it.run { ReminderDto(id, carId, name, date?.toString(), odometerKm, repeatMonths, repeatKm, notified, time?.toString()) } },
            loan?.run { LoanDto(carId, amountGr, firstMonth.toString(), day, count, added, credit?.amountGr, credit?.from?.toString(), credit?.rateNano, credit?.bank.orEmpty().map { BankDto(it.number, it.leftGr, it.paidGr) }) },
        )
        return json.encodeToString(FileDto.serializer(), file).encodeToByteArray()
    }

    fun read(bytes: ByteArray): ReadResult = try {
        val text = bytes.decodeToString()
        // Najpierw sam numer: nowszy plik może mieć zupełnie inny układ
        val header = json.parseToJsonElement(text).jsonObject
        val version = header.getValue("formatVersion").jsonPrimitive.int
        val appVersion = header.getValue("appVersion").jsonPrimitive.int
        if (version > VERSION) ReadResult.TooNew(appVersion) else ReadResult.Ok(json.decodeFromString(FileDto.serializer(), text).toContent())
    } catch (_: IllegalArgumentException) { // także SerializationException
        ReadResult.Damaged
    } catch (_: NoSuchElementException) {
        ReadResult.Damaged
    } catch (_: DateTimeException) {
        ReadResult.Damaged
    }

    private fun toDto(entry: Entry): EntryDto = when (entry) {
        is Refuel -> EntryDto(
            entry.id, entry.carId, "tankowanie", entry.date.toString(), entry.odometerKm, entry.amountGr,
            priceMilli = entry.priceMilli, volumeMl = entry.volumeMl, fuel = entry.fuel, station = entry.station,
            full = entry.full, missedPrevious = entry.missedPrevious, time = entry.time?.toString(),
        )
        is Expense -> EntryDto(
            entry.id, entry.carId, "wydatek", entry.date.toString(), entry.odometerKm, entry.amountGr,
            place = entry.place, items = entry.items.map { ItemDto(it.amountGr, categoryId = it.categoryId, description = it.description) },
            time = entry.time?.toString(),
        )
    }

    private val UID = Regex("[A-Za-z0-9-]{1,64}")

    private fun FileDto.toContent() = BackupContent(
        car.run {
            // Numer trafia do nazw plików i pytań do Dysku
            require(UID.matches(uid))
            Car(
                id, name, fuel, startOdometerKm, make, model, year, plate, vin, tankMl, uid, nowKm?.let { Reading(it, LocalDate.parse(requireNotNull(nowDate))) },
                priceGr?.let { Bought(it, LocalDate.parse(requireNotNull(boughtOn))) }, formerSince?.let { Former(LocalDate.parse(it), stillRepaying ?: false, saleGr, endKm) },
                worthGr?.let { Worth(it, LocalDate.parse(requireNotNull(worthOn))) },
            )
        },
        BuiltInCategories.all + categories.map { Category(it.id, it.name, it.builtIn, it.parentId) }.let { saved ->
            if (formatVersion < TWO_LEVELS) LegacyCategories.own(saved) else saved.filterNot { it.builtIn }
        },
        entries.map { it.toEntry(formatVersion) },
        Instant.parse(createdAt),
        reminders.map { it.run { Reminder(id, carId, name, date?.let(LocalDate::parse), odometerKm, repeatMonths, repeatKm, notified, time?.let(LocalTime::parse)) } },
        oldCategories = formatVersion < TWO_LEVELS,
        loan = loan?.run {
            // Zero zdarzało się po nadpłacie, która zostawiała kilka groszy kredytu
            require(day in 1..31 && count in 1..600 && added in 0..count && amountGr >= 0)
            val credit = creditGr?.let { Credit(it, LocalDate.parse(requireNotNull(creditFrom)), rateNano, bank.map { balance -> BankBalance(balance.number, balance.leftGr, balance.paidGr) }) }
            Loan(carId, amountGr, YearMonth.parse(firstMonth), day, count, added, credit)
        },
    )

    private fun EntryDto.toEntry(version: Int): Entry {
        val day = LocalDate.parse(date)
        return when (kind) {
            "tankowanie" -> Refuel(
                id, carId, day, requireNotNull(odometerKm), amountGr, requireNotNull(priceMilli), requireNotNull(volumeMl),
                requireNotNull(fuel), station, requireNotNull(full), requireNotNull(missedPrevious),
            )
            "wydatek" -> Expense(
                id, carId, day, odometerKm, place = place,
                items = if (version < TWO_LEVELS) {
                    listOf(ExpenseItem(LegacyCategories.newId(requireNotNull(categoryId)), amountGr, description))
                } else {
                    requireNotNull(items).map { ExpenseItem(requireNotNull(it.categoryId), it.amountGr, it.description) }
                }.map { if (version < ONE_POLICY) OldInsurance.upgrade(it) else it },
            )
            // Tylko w kopiach sprzed wersji 4
            "serwis" -> Expense(
                id, carId, day, odometerKm, place = workshop,
                items = requireNotNull(items).map { ExpenseItem(BuiltInCategories.SERVICE, it.amountGr, it.name) },
            )
            else -> throw IllegalArgumentException("Nieznany rodzaj wpisu: $kind")
        }.withTime(time?.let(LocalTime::parse))
    }

    @Serializable
    private class FileDto(
        val formatVersion: Int, val appVersion: Int, val createdAt: String,
        val car: CarDto, val categories: List<CategoryDto>, val entries: List<EntryDto>,
        /** Od wersji 2. */
        val reminders: List<ReminderDto> = emptyList(),
        /** Od wersji 5. */
        val loan: LoanDto? = null,
    )

    @Serializable
    private class LoanDto(
        val carId: Long, val amountGr: Long, val firstMonth: String, val day: Int, val count: Int, val added: Int,
        /** Trzy pola od wersji 7. */
        val creditGr: Long? = null, val creditFrom: String? = null, val rateNano: Long? = null,
        /** Od wersji 12. */
        val bank: List<BankDto> = emptyList(),
    )

    @Serializable
    private class BankDto(val number: Int, val leftGr: Long, val paidGr: Long)

    @Serializable
    private class CarDto(
        val id: Long, val name: String, val fuel: FuelType, val startOdometerKm: Int, val make: String?, val model: String?,
        val year: Int?, val plate: String?, val vin: String?, val tankMl: Long?,
        /** Od wersji 6. */
        val uid: String = Car.FIRST,
        /** Cztery pola od wersji 7. */
        val nowKm: Int? = null, val nowDate: String? = null, val priceGr: Long? = null, val boughtOn: String? = null,
        /** Dwa pola od wersji 9. */
        val formerSince: String? = null, val stillRepaying: Boolean? = null,
        /** Dwa pola od wersji 10. */
        val saleGr: Long? = null, val endKm: Int? = null,
        /** Dwa pola od wersji 14. */
        val worthGr: Long? = null, val worthOn: String? = null,
    )

    @Serializable
    private class CategoryDto(val id: Long, val name: String, val builtIn: Boolean, val parentId: Long? = null)

    @Serializable
    private class ReminderDto(
        val id: Long, val carId: Long, val name: String, val date: String?, val odometerKm: Int?,
        val repeatMonths: Int?, val repeatKm: Int?, val notified: ReminderStage, val time: String? = null,
    )

    @Serializable
    private class ItemDto(
        val amountGr: Long, val categoryId: Long? = null, val description: String? = null,
        /** Do wersji 3. */
        val name: String? = null,
    )

    @Serializable
    private class EntryDto(
        val id: Long, val carId: Long, val kind: String, val date: String, val odometerKm: Int?, val amountGr: Long,
        val priceMilli: Long? = null, val volumeMl: Long? = null, val fuel: FuelType? = null, val station: String? = null,
        val full: Boolean? = null, val missedPrevious: Boolean? = null, val place: String? = null, val items: List<ItemDto>? = null,
        /** Trzy pola do wersji 3. */
        val categoryId: Long? = null, val description: String? = null, val workshop: String? = null,
        /** GG:MM, od wersji 3. */
        val time: String? = null,
    )
}
