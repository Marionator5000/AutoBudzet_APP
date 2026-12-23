package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class DatesTest {
    @Test
    fun `daty po polsku`() {
        assertEquals("Październik 2026", Dates.month(YearMonth.of(2026, 10)))
        assertEquals("03.12", Dates.short(LocalDate.of(2026, 12, 3)))
        assertEquals("3.12.2026", Dates.full(LocalDate.of(2026, 12, 3)))
    }

    @Test
    fun `chwila względem dzisiaj`() {
        val today = LocalDate.of(2026, 12, 23)
        assertEquals("dziś, 7:40", Dates.moment(LocalDateTime.of(2026, 12, 23, 7, 40), today))
        assertEquals("wczoraj, 18:05", Dates.moment(LocalDateTime.of(2026, 12, 22, 18, 5), today))
        assertEquals("21.12.2026, 7:40", Dates.moment(LocalDateTime.of(2026, 12, 21, 7, 40), today))
    }
}
