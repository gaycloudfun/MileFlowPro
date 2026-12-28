package com.mileflow.pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenshotOcrParserTest {

    @Test
    fun parsesUberRidesTripSummary() {
        val sample = """
            Uber Driver
            Trip Details
            Your earnings
            $24.75
            Base fare $14.25
            Tip $5.50
            Promotion $5.00
            Distance: 11.4 mi
            Duration: 28 min
        """.trimIndent()

        val result = ScreenshotOcrParser.parseText(sample)
        assertEquals(PlatformTag.UBER_RIDES, result.platformTag)
        assertEquals(24.75, result.grossAmount ?: 0.0, 0.001)
        assertEquals(11.4, result.miles ?: 0.0, 0.001)
        assertNotNull(result.notes)
    }

    @Test
    fun parsesUberEatsDeliveryAndIgnoresPerMileRate() {
        val sample = """
            Uber Eats Delivery
            $2.10/mi
            Total payout $18.40
            4.2 miles
        """.trimIndent()

        val result = ScreenshotOcrParser.parseText(sample)
        assertEquals(PlatformTag.UBER_EATS, result.platformTag)
        assertEquals(18.40, result.grossAmount ?: 0.0, 0.001)
        assertEquals(4.2, result.miles ?: 0.0, 0.001)
    }

    @Test
    fun parsesLyftEarningsScreenshot() {
        val sample = """
            Lyft Driver
            Ride Earnings
            $32.50
            9.8 mi
        """.trimIndent()

        val result = ScreenshotOcrParser.parseText(sample)
        assertEquals(PlatformTag.LYFT, result.platformTag)
        assertEquals(32.50, result.grossAmount ?: 0.0, 0.001)
        assertEquals(9.8, result.miles ?: 0.0, 0.001)
    }

    @Test
    fun parsesDoorDashScreenshotWithoutMiles() {
        val sample = """
            Dasher
            Dash Total
            $46.20
            Active time: 1h 15m
        """.trimIndent()

        val result = ScreenshotOcrParser.parseText(sample)
        assertEquals(PlatformTag.DOORDASH, result.platformTag)
        assertEquals(46.20, result.grossAmount ?: 0.0, 0.001)
        assertNull(result.miles)
    }

    @Test
    fun handlesCommaFormattedPayout() {
        val sample = """
            Uber Weekly Summary
            Total earnings
            $1,245.60
            640.5 mi
        """.trimIndent()

        val result = ScreenshotOcrParser.parseText(sample)
        assertEquals(PlatformTag.UBER_RIDES, result.platformTag)
        assertEquals(1245.60, result.grossAmount ?: 0.0, 0.001)
        assertEquals(640.5, result.miles ?: 0.0, 0.001)
    }
}
