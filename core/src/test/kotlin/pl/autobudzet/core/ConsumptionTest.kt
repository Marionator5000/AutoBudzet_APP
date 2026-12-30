package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConsumptionTest {
    private fun segments(vararg entries: Entry) = Consumption.segments(entries.toList(), FuelType.BENZYNA)

    @Test
    fun `od pełnego do pełnego`() {
        val segment = segments(refuel(1, "11-29", 83681), refuel(2, "12-21", 84320, 44.1)).single()
        assertEquals(Segment(endEntryId = 2, endDate = day("12-21"), km = 639, volumeMl = 44100, startEntryId = 1), segment)
        assertEquals(6901L, segment.mlPer100Km)
    }

    @Test
    fun `pierwsze pełne tankowanie nie ma spalania`() =
        assertEquals(emptyList<Segment>(), segments(refuel(1, "11-29", 83681)))

    @Test
    fun `częściowe tankowanie wchodzi do następnego pełnego`() {
        val segment = segments(
            refuel(1, "11-29", 83681), refuel(2, "12-10", 84000, 20.0, full = false), refuel(3, "12-21", 84320, 24.1),
        ).single()
        assertEquals(3L, segment.endEntryId)
        assertEquals(44100L, segment.volumeMl)
        assertEquals(6901L, segment.mlPer100Km)
    }

    @Test
    fun `częściowe przed pierwszym pełnym nie liczy się do niczego`() {
        val segment = segments(
            refuel(1, "11-01", 83000, 15.0, full = false), refuel(2, "11-29", 83681), refuel(3, "12-21", 84320, 44.1),
        ).single()
        assertEquals(44100L, segment.volumeMl)
    }

    @Test
    fun `pominięte tankowanie przed pełnym - liczenie rusza od nowa`() {
        val result = segments(
            refuel(1, "10-01", 80000), refuel(2, "11-29", 83681, missed = true), refuel(3, "12-21", 84320, 44.1),
        )
        assertEquals(listOf(3L), result.map { it.endEntryId })
    }

    @Test
    fun `pominięte tankowanie przed częściowym unieważnia cały odcinek`() {
        val result = segments(
            refuel(1, "11-01", 83000), refuel(2, "11-15", 83500, 20.0, full = false, missed = true),
            refuel(3, "11-29", 83681), refuel(4, "12-21", 84320, 44.1),
        )
        assertEquals(listOf(4L), result.map { it.endEntryId })
    }

    @Test
    fun `niższy przebieg to nowy licznik`() {
        val result = segments(refuel(1, "11-01", 83000), refuel(2, "11-29", 100), refuel(3, "12-21", 739, 44.1))
        assertEquals(listOf(3L), result.map { it.endEntryId })
        assertEquals(639, result.single().km)
    }

    @Test
    fun `nowy licznik zapisany w serwisie między tankowaniami unieważnia odcinek`() {
        val result = segments(
            refuel(1, "11-01", 1000), service(2, "11-10", 50, "Licznik" to 90000),
            refuel(3, "11-29", 1500), refuel(4, "12-21", 2139, 44.1),
        )
        assertEquals(listOf(4L), result.map { it.endEntryId })
    }

    @Test
    fun `dwa tankowania jednego dnia wpisane w odwrotnej kolejności`() {
        val result = segments(refuel(1, "12-20", 83681), refuel(3, "12-21", 84320, 44.1), refuel(2, "12-21", 84500, 12.0))
        assertEquals(listOf(3L, 2L), result.map { it.endEntryId })
        assertEquals(listOf(639, 180), result.map { it.km })
    }

    @Test
    fun `pełne tankowanie dopisane wstecz dzieli odcinek na dwa`() {
        val result = segments(refuel(1, "11-01", 83000), refuel(2, "12-21", 84320, 44.1), refuel(3, "11-29", 83681, 45.0))
        assertEquals(listOf(3L, 2L), result.map { it.endEntryId })
    }

    @Test
    fun `ten sam przebieg w dwóch pełnych nie daje spalania`() =
        assertEquals(emptyList<Segment>(), segments(refuel(1, "12-20", 84320), refuel(2, "12-21", 84320, 5.0)))

    @Test
    fun `każde paliwo liczy się osobno`() {
        val entries = listOf(
            refuel(1, "12-01", 1000), refuel(2, "12-02", 1100, fuel = FuelType.LPG),
            refuel(3, "12-10", 1600, 50.0, fuel = FuelType.LPG), refuel(4, "12-20", 2000, 10.0),
        )
        assertEquals(listOf(10000L), Consumption.segments(entries, FuelType.LPG).map { it.mlPer100Km })
        assertEquals(listOf(1000L), Consumption.segments(entries, FuelType.BENZYNA).map { it.mlPer100Km })
    }

    @Test
    fun `średnia to litry przez kilometry, a nie średnia ze średnich`() {
        fun segment(km: Int, litres: Int) = Segment(1, day("12-21"), km, litres * 1000L)
        assertEquals(6000L, Consumption.average(listOf(segment(100, 6), segment(600, 36))))
        assertEquals(9286L, Consumption.average(listOf(segment(100, 5), segment(600, 60))))
        assertNull(Consumption.average(emptyList()))
    }
}
