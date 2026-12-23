package pl.autobudzet.app.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import pl.autobudzet.core.Car
import pl.autobudzet.core.Category
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import pl.autobudzet.core.Service
import pl.autobudzet.core.ServiceItem
import pl.autobudzet.core.withTime
import java.time.LocalDate
import java.time.LocalTime

@Entity(tableName = "cars")
data class CarRow(
    @PrimaryKey val id: Long,
    val name: String,
    val fuel: String,
    val startOdometerKm: Int,
    val make: String?,
    val model: String?,
    val year: Int?,
    val plate: String?,
    val vin: String?,
    val tankMl: Long?,
)

@Entity(tableName = "categories")
data class CategoryRow(@PrimaryKey(autoGenerate = true) val id: Long, val name: String, val builtIn: Boolean)

/** Wszystkie rodzaje wpisów w jednej tabeli, żeby numer wpisu był jednoznaczny. Pola nieużywane przez rodzaj są puste. */
@Entity(
    tableName = "entries",
    foreignKeys = [
        ForeignKey(CarRow::class, ["id"], ["carId"]),
        ForeignKey(CategoryRow::class, ["id"], ["categoryId"]),
    ],
    indices = [Index("carId"), Index("categoryId"), Index("date")],
)
data class EntryRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val carId: Long,
    val kind: String,
    /** RRRR-MM-DD */
    val date: String,
    val odometerKm: Int?,
    val amountGr: Long,
    val priceMilli: Long? = null,
    val volumeMl: Long? = null,
    val fuel: String? = null,
    val station: String? = null,
    val full: Boolean? = null,
    val missedPrevious: Boolean? = null,
    val categoryId: Long? = null,
    val description: String? = null,
    val workshop: String? = null,
    /** GG:MM */
    val time: String? = null,
)

@Entity(
    tableName = "service_items",
    primaryKeys = ["entryId", "position"],
    foreignKeys = [ForeignKey(EntryRow::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE)],
)
data class ServiceItemRow(val entryId: Long, val position: Int, val name: String, val amountGr: Long)

@Entity(tableName = "reminders", foreignKeys = [ForeignKey(CarRow::class, ["id"], ["carId"])], indices = [Index("carId")])
data class ReminderRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val carId: Long,
    val name: String,
    /** RRRR-MM-DD */
    val date: String?,
    val odometerKm: Int?,
    val repeatMonths: Int?,
    val repeatKm: Int?,
    val notified: String,
)

data class EntryWithItems(
    @Embedded val entry: EntryRow,
    @Relation(parentColumn = "id", entityColumn = "entryId") val items: List<ServiceItemRow>,
)

private const val REFUEL = "TANKOWANIE"
private const val EXPENSE = "WYDATEK"
private const val SERVICE = "SERWIS"

fun CarRow.toCar() = Car(id, name, FuelType.valueOf(fuel), startOdometerKm, make, model, year, plate, vin, tankMl)

fun Car.toRow() = CarRow(id, name, fuel.name, startOdometerKm, make, model, year, plate, vin, tankMl)

fun CategoryRow.toCategory() = Category(id, name, builtIn)

fun Category.toRow() = CategoryRow(id, name, builtIn)

fun ReminderRow.toReminder() =
    Reminder(id, carId, name, date?.let(LocalDate::parse), odometerKm, repeatMonths, repeatKm, ReminderStage.valueOf(notified))

fun Reminder.toRow() = ReminderRow(id, carId, name, date?.toString(), odometerKm, repeatMonths, repeatKm, notified.name)

fun EntryWithItems.toEntry(): Entry = with(entry) {
    val day = LocalDate.parse(date)
    when (kind) {
        REFUEL -> Refuel(
            id, carId, day, odometerKm!!, amountGr, priceMilli!!, volumeMl!!, FuelType.valueOf(fuel!!), station, full!!, missedPrevious!!,
        )
        EXPENSE -> Expense(id, carId, day, odometerKm, amountGr, categoryId!!, description)
        SERVICE -> Service(id, carId, day, odometerKm!!, workshop, items.sortedBy { it.position }.map { ServiceItem(it.name, it.amountGr) })
        else -> error("Nieznany rodzaj wpisu: $kind")
    }.withTime(time?.let(LocalTime::parse))
}

fun Entry.toRow(): EntryRow = when (this) {
    is Refuel -> EntryRow(
        id, carId, REFUEL, date.toString(), odometerKm, amountGr, priceMilli = priceMilli, volumeMl = volumeMl,
        fuel = fuel.name, station = station, full = full, missedPrevious = missedPrevious,
    )
    is Expense -> EntryRow(id, carId, EXPENSE, date.toString(), odometerKm, amountGr, categoryId = categoryId, description = description)
    is Service -> EntryRow(id, carId, SERVICE, date.toString(), odometerKm, amountGr, workshop = workshop)
}.copy(time = time?.toString())

fun Entry.itemRows(entryId: Long): List<ServiceItemRow> =
    if (this is Service) items.mapIndexed { i, item -> ServiceItemRow(entryId, i, item.name, item.amountGr) } else emptyList()
