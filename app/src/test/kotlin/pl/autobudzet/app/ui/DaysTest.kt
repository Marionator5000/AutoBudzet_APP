package pl.autobudzet.app.ui

import java.time.Duration
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DaysTest {
    @Test fun `po północy przychodzi następny dzień, choć nic innego się nie zmieniło`() = runTest {
        val evening = LocalDate.of(2026, 12, 31)
        // Ekran otwarty o 23:00
        val days = days({ if (currentTime < 3_600_000) evening else evening.plusDays(1) }) { Duration.ofHours(1) }.take(2).toList()
        assertEquals(listOf(evening, LocalDate.of(2027, 1, 1)), days)
        assertEquals("bez sprawdzania co chwilę", 3_601_000, currentTime)
    }
}
