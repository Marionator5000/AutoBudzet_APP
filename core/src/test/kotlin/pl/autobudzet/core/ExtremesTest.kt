package pl.autobudzet.core

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** Liczby i pliki, których nikt celowo nie wpisze, ale mogą się zdarzyć. */
class ExtremesTest {
    private val day = LocalDate.of(2026, 12, 1)
    private val car = Car(1, "Auto", FuelType.BENZYNA, 0)
    private val loan = Loan(1, 100000, YearMonth.of(2026, 1), 10, 12, 1, Credit(1000000, day))

    @Test fun `z ogromnych liczb nie wychodzi ujemna ani przypadkowa kwota`() {
        for (digits in 1..12) {
            val value = Numbers.parse("9".repeat(digits), 3)!!
            val amount = RefuelCalculator.complete(RefuelValues(value, null, value, null)).amountGr
            if (value <= RefuelCalculator.LARGEST) assertEquals(value / 1000 * (value / 1000) * 100, amount, "cyfr: $digits") else assertNull(amount, "cyfr: $digits")
        }
    }

    private fun backup(change: (String) -> String): ReadResult {
        val bytes = BackupFormat.write(car, BuiltInCategories.all, emptyList(), 35, Instant.parse("2026-12-01T10:00:00Z"), emptyList(), loan)
        val text = change(bytes.decodeToString())
        return BackupFormat.read(text.encodeToByteArray())
    }

    @Test fun `kopia z ratami, jakich nie ma, jest uszkodzona`() {
        assertEquals(loan, assertIs<ReadResult.Ok>(backup { it }).content.loan)
        listOf("\"day\": 10" to "\"day\": 0", "\"day\": 10" to "\"day\": 32", "\"count\": 12" to "\"count\": -5", "\"count\": 12" to "\"count\": 0", "\"added\": 1" to "\"added\": 13").forEach { (from, to) ->
            assertEquals(ReadResult.Damaged, backup { text -> assertTrue(from in text); text.replace(from, to) }, to)
        }
    }

    /** Tak zapisywały się raty po nadpłacie, która zostawiła kilka groszy kredytu. */
    @Test fun `kopia z ratą zero złotych dalej się wczytuje`() {
        val read = assertIs<ReadResult.Ok>(backup { it.replace("\"amountGr\": ${loan.amountGr}", "\"amountGr\": 0") })
        assertEquals(loan.copy(amountGr = 0), read.content.loan)
    }

    @Test fun `obniżona rata nigdy nie wynosi zero`() {
        val big = loan.copy(count = 60, amountGr = 20000, added = 0, firstMonth = YearMonth.of(2027, 1))
        val shorter = big.overpay(999_990, day, emptyList(), day)
        assertEquals(10, shorter.leftGr)
        assertEquals(1, big.lowerAmountGr(emptyList(), shorter))
    }

    @Test fun `ucięty, pusty i cudzy plik to uszkodzona kopia, a nie awaria`() {
        val bytes = BackupFormat.write(car, BuiltInCategories.all, listOf(Expense(1, 1, day, null, listOf(ExpenseItem(BuiltInCategories.CAR_WASH, 100)))), 35, Instant.EPOCH)
        for (size in 0..bytes.size - 3 step 97) assertEquals(ReadResult.Damaged, BackupFormat.read(bytes.copyOf(size)), "bajtów: $size")
        for (text in listOf("[]", "null", "{\"formatVersion\":{}}", "{\"formatVersion\":12,\"appVersion\":1,\"x\":" + "[".repeat(200_000))) assertEquals(ReadResult.Damaged, BackupFormat.read(text.toByteArray()), text.take(30))
        assertEquals(ReadResult.Damaged, BackupFormat.read(ByteArray(5000) { (it * 7).toByte() }))
    }

    @Test fun `emoji, cudzysłowy i nowe linie przechodzą przez kopię i CSV`() {
        val text = "Zażółć 🚗👨‍👩‍👧 \"cudzysłów\"; średnik\nnowa linia\t=1+1"
        val entries = listOf<Entry>(Expense(1, 1, day, null, listOf(ExpenseItem(BuiltInCategories.CAR_WASH, 100, text)), place = "ŁÓDŹ 🅿️"))
        assertEquals(entries, (BackupFormat.read(BackupFormat.write(car, BuiltInCategories.all, entries, 35, Instant.EPOCH)) as ReadResult.Ok).content.entries)
        val read = CsvFormat.read(CsvFormat.write(entries, BuiltInCategories.all, listOf(car)), listOf(car), car, day).rows.single().entry as Expense
        assertEquals(text to "ŁÓDŹ 🅿️", read.items.single().description to read.place)
    }
}
