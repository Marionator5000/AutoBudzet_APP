package pl.autobudzet.app.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import pl.autobudzet.core.BankBalance
import pl.autobudzet.core.Bought
import pl.autobudzet.core.Car
import pl.autobudzet.core.Category
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Former
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Reading
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import pl.autobudzet.core.Worth
import pl.autobudzet.core.withTime

@Entity(tableName = "cars", indices = [Index("uid", unique = true)])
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
    val uid: String,
    val nowKm: Int? = null,
    /** RRRR-MM-DD */
    val nowDate: String? = null,
    val priceGr: Long? = null,
    /** RRRR-MM-DD */
    val boughtOn: String? = null,
    /** RRRR-MM-DD */
    val formerSince: String? = null,
    val stillRepaying: Boolean? = null,
    val saleGr: Long? = null,
    /** Przebieg z dnia rozstania. */
    val endKm: Int? = null,
    val worthGr: Long? = null,
    /** RRRR-MM-DD */
    val worthOn: String? = null,
)

@Entity(tableName = "categories")
data class CategoryRow(@PrimaryKey(autoGenerate = true) val id: Long, val name: String, val builtIn: Boolean, val parentId: Long? = null)

/** Wszystkie rodzaje wpisów w jednej tabeli, żeby numer wpisu był jednoznaczny. Pola nieużywane przez rodzaj są puste. */
@Entity(
    tableName = "entries",
    foreignKeys = [
        ForeignKey(CarRow::class, ["id"], ["carId"]),
    ],
    indices = [Index("carId"), Index("date")],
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
    val place: String? = null,
    /** GG:MM */
    val time: String? = null,
)

@Entity(
    tableName = "expense_items",
    primaryKeys = ["entryId", "position"],
    foreignKeys = [
        ForeignKey(EntryRow::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(CategoryRow::class, ["id"], ["categoryId"]),
    ],
    indices = [Index("categoryId")],
)
data class ExpenseItemRow(val entryId: Long, val position: Int, val categoryId: Long, val amountGr: Long, val description: String?)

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
    /** GG:MM; puste, gdy zostaje zwykła pora. */
    val time: String? = null,
)

/** Klucz to auto, więc rat naraz nie może być więcej niż jedne. */
@Entity(tableName = "loans", foreignKeys = [ForeignKey(CarRow::class, ["id"], ["carId"])])
data class LoanRow(
    @PrimaryKey val carId: Long,
    val amountGr: Long,
    /** RRRR-MM */
    val firstMonth: String,
    val day: Int,
    val count: Int,
    val added: Int,
    val creditGr: Long? = null,
    /** RRRR-MM-DD */
    val creditFrom: String? = null,
    val rateNano: Long? = null,
    /** Kwoty z banku: numer raty, ile zostało i ile do niej wpłacono, na przykład „12:5011990:1494000”, oddzielone średnikami. */
    val bank: String? = null,
)

data class EntryWithItems(
    @Embedded val entry: EntryRow,
    @Relation(parentColumn = "id", entityColumn = "entryId") val items: List<ExpenseItemRow>,
)

private const val REFUEL = "TANKOWANIE"
private const val EXPENSE = "WYDATEK"

fun CarRow.toCar() = Car(
    id, name, FuelType.valueOf(fuel), startOdometerKm, make, model, year, plate, vin, tankMl, uid, nowKm?.let { Reading(it, LocalDate.parse(nowDate)) },
    priceGr?.let { Bought(it, LocalDate.parse(boughtOn)) }, formerSince?.let { Former(LocalDate.parse(it), stillRepaying ?: false, saleGr, endKm) },
    worthGr?.let { Worth(it, LocalDate.parse(worthOn)) },
)

fun Car.toRow() = CarRow(
    id, name, fuel.name, startOdometerKm, make, model, year, plate, vin, tankMl, uid, now?.km, now?.date?.toString(), bought?.priceGr, bought?.date?.toString(), former?.since?.toString(), former?.repaying,
    former?.saleGr, former?.km, worth?.priceGr, worth?.date?.toString(),
)

fun CategoryRow.toCategory() = Category(id, name, builtIn, parentId)

fun Category.toRow() = CategoryRow(id, name, builtIn, parentId)

fun ReminderRow.toReminder() =
    Reminder(id, carId, name, date?.let(LocalDate::parse), odometerKm, repeatMonths, repeatKm, ReminderStage.valueOf(notified), time?.let(LocalTime::parse))

fun Reminder.toRow() = ReminderRow(id, carId, name, date?.toString(), odometerKm, repeatMonths, repeatKm, notified.name, time?.toString())

fun LoanRow.toLoan() = Loan(
    carId, amountGr, YearMonth.parse(firstMonth), day, count, added, creditGr?.let { Credit(it, LocalDate.parse(creditFrom), rateNano, balances(bank)) },
)

private fun balances(text: String?): List<BankBalance> =
    text?.split(';').orEmpty().map { it.split(':') }.map { (number, left, paid) -> BankBalance(number.toInt(), left.toLong(), paid.toLong()) }

fun Loan.toRow() = LoanRow(carId, amountGr, firstMonth.toString(), day, count, added, credit?.amountGr, credit?.from?.toString(), credit?.rateNano, credit?.bank?.takeIf { it.isNotEmpty() }?.joinToString(";") { "${it.number}:${it.leftGr}:${it.paidGr}" })

fun EntryWithItems.toEntry(): Entry = with(entry) {
    val day = LocalDate.parse(date)
    when (kind) {
        REFUEL -> Refuel(
            id, carId, day, odometerKm!!, amountGr, priceMilli!!, volumeMl!!, FuelType.valueOf(fuel!!), station, full!!, missedPrevious!!,
        )
        EXPENSE -> Expense(id, carId, day, odometerKm, items.sortedBy { it.position }.map { ExpenseItem(it.categoryId, it.amountGr, it.description) }, place)
        else -> error("Nieznany rodzaj wpisu: $kind")
    }.withTime(time?.let(LocalTime::parse))
}

fun Entry.toRow(): EntryRow = when (this) {
    is Refuel -> EntryRow(
        id, carId, REFUEL, date.toString(), odometerKm, amountGr, priceMilli = priceMilli, volumeMl = volumeMl,
        fuel = fuel.name, station = station, full = full, missedPrevious = missedPrevious,
    )
    is Expense -> EntryRow(id, carId, EXPENSE, date.toString(), odometerKm, amountGr, place = place)
}.copy(time = time?.toString())

fun Entry.itemRows(entryId: Long): List<ExpenseItemRow> =
    if (this is Expense) items.mapIndexed { i, item -> ExpenseItemRow(entryId, i, item.categoryId, item.amountGr, item.description) } else emptyList()
