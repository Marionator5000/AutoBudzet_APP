package pl.autobudzet.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate

data class BackupContent(val car: Car, val categories: List<Category>, val entries: List<Entry>, val createdAt: Instant)

sealed interface ReadResult {
    data class Ok(val content: BackupContent) : ReadResult

    /** Plik z nowszej wersji aplikacji: trzeba ją najpierw zaktualizować. */
    data class TooNew(val appVersion: Int) : ReadResult
    data object Damaged : ReadResult
}

/** Plik kopii: czytelny JSON, niezależny od układu bazy. Zmiana znaczenia pól wymaga nowego numeru [VERSION]. */
object BackupFormat {
    const val VERSION = 1

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun write(car: Car, categories: List<Category>, entries: List<Entry>, appVersion: Int, at: Instant): ByteArray {
        val file = FileDto(
            VERSION, appVersion, at.toString(),
            car.run { CarDto(id, name, fuel, startOdometerKm, make, model, year, plate, vin, tankMl) },
            categories.map { CategoryDto(it.id, it.name, it.builtIn) },
            entries.map(::toDto),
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
            full = entry.full, missedPrevious = entry.missedPrevious,
        )
        is Expense -> EntryDto(
            entry.id, entry.carId, "wydatek", entry.date.toString(), entry.odometerKm, entry.amountGr,
            categoryId = entry.categoryId, description = entry.description,
        )
        is Service -> EntryDto(
            entry.id, entry.carId, "serwis", entry.date.toString(), entry.odometerKm, entry.amountGr,
            workshop = entry.workshop, items = entry.items.map { ItemDto(it.name, it.amountGr) },
        )
    }

    private fun FileDto.toContent() = BackupContent(
        car.run { Car(id, name, fuel, startOdometerKm, make, model, year, plate, vin, tankMl) },
        categories.map { Category(it.id, it.name, it.builtIn) },
        entries.map { it.toEntry() },
        Instant.parse(createdAt),
    )

    private fun EntryDto.toEntry(): Entry {
        val day = LocalDate.parse(date)
        return when (kind) {
            "tankowanie" -> Refuel(
                id, carId, day, requireNotNull(odometerKm), amountGr, requireNotNull(priceMilli), requireNotNull(volumeMl),
                requireNotNull(fuel), station, requireNotNull(full), requireNotNull(missedPrevious),
            )
            "wydatek" -> Expense(id, carId, day, odometerKm, amountGr, requireNotNull(categoryId), description)
            "serwis" -> Service(id, carId, day, requireNotNull(odometerKm), workshop, requireNotNull(items).map { ServiceItem(it.name, it.amountGr) })
            else -> throw IllegalArgumentException("Nieznany rodzaj wpisu: $kind")
        }
    }

    @Serializable
    private class FileDto(
        val formatVersion: Int, val appVersion: Int, val createdAt: String,
        val car: CarDto, val categories: List<CategoryDto>, val entries: List<EntryDto>,
    )

    @Serializable
    private class CarDto(
        val id: Long, val name: String, val fuel: FuelType, val startOdometerKm: Int, val make: String?, val model: String?,
        val year: Int?, val plate: String?, val vin: String?, val tankMl: Long?,
    )

    @Serializable
    private class CategoryDto(val id: Long, val name: String, val builtIn: Boolean)

    @Serializable
    private class ItemDto(val name: String, val amountGr: Long)

    @Serializable
    private class EntryDto(
        val id: Long, val carId: Long, val kind: String, val date: String, val odometerKm: Int?, val amountGr: Long,
        val priceMilli: Long? = null, val volumeMl: Long? = null, val fuel: FuelType? = null, val station: String? = null,
        val full: Boolean? = null, val missedPrevious: Boolean? = null, val categoryId: Long? = null, val description: String? = null,
        val workshop: String? = null, val items: List<ItemDto>? = null,
    )
}
