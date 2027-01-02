package com.mileflow.pro

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZonedDateTime

class MileFlowUiStateTest {

    private val dec31 = at(2026, 12, 31, 23, 30)
    private val jan1 = at(2027, 1, 1, 0, 15)

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, BenefitWeekHelper.CALIFORNIA_ZONE)
            .toInstant()
            .toEpochMilli()

    private fun trip(time: Long, miles: Double) =
        MileageLogEntity.fromTrip(miles, PlatformTag.LYFT, timestampMillis = time)

    private fun earning(time: Long, amount: Double) =
        EarningsEntity.fromTrip(time, amount, PlatformTag.LYFT)

    private fun toll(time: Long, amount: Double) = ExpenseEntity(
        timestamp = time,
        amount = amount,
        category = "Toll",
        irsBucket = IrsBucket.TOLLS_AND_PARKING,
        vendor = "FasTrak",
        platformTag = PlatformTag.LYFT
    )

    @Test
    fun tripsAreClassifiedByCaliforniaYear() {
        assertEquals(MileagePeriod.OUTSIDE_2026, trip(at(2025, 12, 31, 23, 30), 1.0).period)
        assertEquals(MileagePeriod.H1_2026, trip(at(2026, 1, 1, 0, 15), 1.0).period)
        assertEquals(MileagePeriod.H2_2026, trip(dec31, 1.0).period)
        assertEquals(MileagePeriod.Y2027, trip(jan1, 1.0).period)
    }

    @Test
    fun resavingManualMilesDoesNotAddLoggedMilesAgain() {
        fun stateWith(settings: AppSettingsEntity) =
            buildUiState(emptyList(), emptyList(), listOf(trip(dec31, 10.0)), settings, dec31)

        val before = stateWith(AppSettingsEntity(manualH2Miles = 100.0))
        val after = stateWith(AppSettingsEntity(manualH2Miles = before.manualH2Miles))

        assertEquals(110.0, before.h2Miles, 0.001)
        assertEquals(110.0, after.h2Miles, 0.001)
    }

    @Test
    fun yearTotalsSeparate2026And2027WhileEddWeekSpansNewYear() {
        val state = buildUiState(
            expenses = listOf(toll(dec31, 5.0), toll(jan1, 7.0)),
            earnings = listOf(earning(dec31, 100.0), earning(jan1, 60.0)),
            mileageLogs = listOf(trip(dec31, 10.0), trip(jan1, 20.0)),
            settings = AppSettingsEntity(weeklyBenefitAmount = 300.0),
            nowMillis = jan1
        )

        assertEquals(10.0, state.taxComparison.totalMiles, 0.001)
        assertEquals(5.0, state.taxComparison.tollsAndParking, 0.001)
        assertEquals(100.0, state.totalGrossEarnings, 0.001)

        assertEquals(20.0, state.miles2027, 0.001)
        assertEquals(20.0, state.taxComparison2027.totalMiles, 0.001)
        assertEquals(7.0, state.taxComparison2027.tollsAndParking, 0.001)
        assertEquals(60.0, state.totalGrossEarnings2027, 0.001)

        assertEquals(2, state.mileageLogs.size)
        // $160 for the week, 25% disregarded, so $120 comes off the user's own $300.
        assertEquals(160.0, state.currentWeekEddEstimate.grossWeeklyEarnings, 0.001)
        assertEquals(180.0, state.currentWeekEddEstimate.estimatedBenefitPayment, 0.001)
    }
}
