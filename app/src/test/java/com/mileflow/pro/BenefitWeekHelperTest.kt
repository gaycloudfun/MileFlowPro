package com.mileflow.pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime

class BenefitWeekHelperTest {

    private val zone = BenefitWeekHelper.CALIFORNIA_ZONE

    @Test
    fun sundayMapsToItselfAsWeekStart() {
        val sunday = LocalDate.of(2026, 12, 20)
        val week = BenefitWeekHelper.getBenefitWeek(sunday, zone)

        assertEquals(DayOfWeek.SUNDAY, week.startDate.dayOfWeek)
        assertEquals(DayOfWeek.SATURDAY, week.endDate.dayOfWeek)
        assertEquals("2026-12-20", week.startDateIso)
        assertEquals("2026-12-26", week.endDateIso)
    }

    @Test
    fun saturdayLateNightStaysInSameBenefitWeek() {
        val saturdayNightMillis = ZonedDateTime.of(2026, 12, 26, 23, 59, 59, 0, zone)
            .toInstant()
            .toEpochMilli()

        assertEquals("2026-12-20", BenefitWeekHelper.getBenefitWeekStartIso(saturdayNightMillis, zone))
    }

    @Test
    fun sundayMidnightStartsNextBenefitWeek() {
        val sundayMidnightMillis = ZonedDateTime.of(2026, 12, 27, 0, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()

        assertEquals("2026-12-27", BenefitWeekHelper.getBenefitWeekStartIso(sundayMidnightMillis, zone))
    }

    @Test
    fun containsChecksHalfOpenBounds() {
        val week = BenefitWeekHelper.getBenefitWeek(LocalDate.of(2026, 12, 22), zone)

        assertTrue(week.contains(week.startEpochMillis))
        assertTrue(week.contains(week.endEpochMillisExclusive - 1L))
        assertFalse(week.contains(week.startEpochMillis - 1L))
        assertFalse(week.contains(week.endEpochMillisExclusive))
    }

    @Test
    fun earningsEntityFromTripPopulatesBenefitWeekStart() {
        val wednesdayMillis = ZonedDateTime.of(2026, 12, 23, 18, 30, 0, 0, zone)
            .toInstant()
            .toEpochMilli()

        val entry = EarningsEntity.fromTrip(
            tripCompletionTimestamp = wednesdayMillis,
            grossAmount = 42.50,
            platformTag = PlatformTag.UBER_RIDES
        )

        assertEquals("2026-12-20", entry.benefitWeekStart)
        assertEquals(42.50, entry.grossAmount, 0.001)
        assertEquals(PlatformTag.UBER_RIDES, entry.platformTag)
    }
}
