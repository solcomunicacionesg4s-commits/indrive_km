package com.example.indrivecalc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class TripTextParserTest {
    @Test
    fun sumsPickupAndTripDistancesButDoesNotDoubleCountRepeatedValues() {
        val trip = TripTextParser.parse(
            "6 min 1,8 km 29 min 12,8 km ~1,8 km COL\$20,000"
        )

        assertNotNull(trip)
        assertEquals(20_000.0, trip!!.priceCop, 0.0)
        assertEquals(14.6, trip.totalKm, 0.0001)
    }

    @Test
    fun convertsMetersToKilometersBeforeSumming() {
        val trip = TripTextParser.parse("\$20.000 1 km 350 m")

        assertNotNull(trip)
        assertEquals(1.35, trip!!.totalKm, 0.0001)
    }

    @Test
    fun countsEqualDistancesWhenTheyBelongToSeparateTimedLegs() {
        val trip = TripTextParser.parse(
            "6 min 1,8 km 29 min 1,8 km ~1,8 km COL\$20,000"
        )

        assertNotNull(trip)
        assertEquals(3.6, trip!!.totalKm, 0.0001)
    }

    @Test
    fun sumsRouteAndPickupMetersForNewOfferLayout() {
        val trip = TripTextParser.parse(
            "22 min 9.2 km ~491 metro A Calle 6b 28-41 COL\$17.000"
        )

        assertNotNull(trip)
        assertEquals(17_000.0, trip!!.priceCop, 0.0)
        assertEquals(9.691, trip.totalKm, 0.0001)
    }
}
