package pl.autobudzet.app.ui

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/** Dzisiejszy dzień, a po północy następny, choćby ekran był cały czas otwarty. */
fun days(today: () -> LocalDate, untilMidnight: () -> Duration = ::untilMidnight): Flow<LocalDate> = flow {
    while (true) {
        emit(today())
        delay(untilMidnight().toMillis() + 1_000)
    }
}.distinctUntilChanged()

private fun untilMidnight(): Duration = LocalDateTime.now().let { Duration.between(it, it.toLocalDate().plusDays(1).atStartOfDay()) }
