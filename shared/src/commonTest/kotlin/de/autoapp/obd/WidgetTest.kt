package de.autoapp.obd

import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.CarProfile
import de.autoapp.obd.data.Parking
import de.autoapp.obd.data.Trip
import de.autoapp.obd.data.WidgetSnapshot
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WidgetTest {
    private val parked = LocalDateTime(2026, 12, 1, 18, 4)
    private val base = AppData(
        profile = CarProfile(tankCapacityL = 50.0),
        fuelLiters = 9.0,
        learnedAvg = 10.0,
        parking = Parking(parked, 52.5, 13.4, "Abgestellt"),
        trips = listOf(Trip(1, LocalDateTime(2026, 12, 1, 17, 40), end = LocalDateTime(2026, 12, 1, 18, 3), endAddress = "Hauptstraße 12")),
    )

    @Test
    fun parkedShowsTankRangeAndAddress() {
        val s = WidgetSnapshot.of(base)
        assertEquals(18, s.fuelPct)
        assertEquals(90, s.rangeKm)
        assertTrue(s.lowRange)
        assertEquals("Hauptstraße 12", s.parkAddress)
        assertEquals(parked.toString(), s.parkedSince)
        assertNull(s.drivingSince)
        assertTrue(s.json().contains("\"rangeKm\":90"))
    }

    @Test
    fun whileDrivingOnlyOneUpdate() {
        val trip = Trip(2, LocalDateTime(2026, 12, 1, 19, 0))
        val a = WidgetSnapshot.of(base.copy(currentTrip = trip))
        val b = WidgetSnapshot.of(base.copy(currentTrip = trip, fuelLiters = 8.0))
        assertNull(a.parkedSince)
        assertEquals(a.changeKey, b.changeKey)
    }
}
