package com.mileflow.pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EddCalculatorTest {

    @Test
    fun zeroEarningsLeavesFullWeeklyBenefitAmount() {
        val result = EddCalculator.estimateWeeklyBenefit(grossWeeklyEarnings = 0.0, weeklyBenefitAmount = 450.0)

        assertEquals(0.0, result.disregardedEarnings, 0.001)
        assertEquals(0.0, result.deductibleEarnings, 0.001)
        assertEquals(450.0, result.estimatedBenefitPayment, 0.001)
        assertFalse(result.isFullyReduced)
    }

    @Test
    fun earningsAtOrBelow100DisregardFirst25Dollars() {
        val result = EddCalculator.estimateWeeklyBenefit(grossWeeklyEarnings = 100.0, weeklyBenefitAmount = 450.0)

        assertEquals(25.0, result.disregardedEarnings, 0.001)
        assertEquals(75.0, result.deductibleEarnings, 0.001)
        assertEquals(375.0, result.estimatedBenefitPayment, 0.001)
        assertFalse(result.isFullyReduced)
    }

    @Test
    fun earningsUnder25DisregardEntireAmount() {
        val result = EddCalculator.estimateWeeklyBenefit(grossWeeklyEarnings = 18.0, weeklyBenefitAmount = 300.0)

        assertEquals(18.0, result.disregardedEarnings, 0.001)
        assertEquals(0.0, result.deductibleEarnings, 0.001)
        assertEquals(300.0, result.estimatedBenefitPayment, 0.001)
        assertFalse(result.isFullyReduced)
    }

    @Test
    fun earningsOver100Disregard25Percent() {
        val result = EddCalculator.estimateWeeklyBenefit(grossWeeklyEarnings = 200.0, weeklyBenefitAmount = 450.0)

        assertEquals(50.0, result.disregardedEarnings, 0.001)
        assertEquals(150.0, result.deductibleEarnings, 0.001)
        assertEquals(300.0, result.estimatedBenefitPayment, 0.001)
        assertFalse(result.isFullyReduced)
    }

    @Test
    fun highEarningsFullyReduceBenefitToZero() {
        val result = EddCalculator.estimateWeeklyBenefit(grossWeeklyEarnings = 700.0, weeklyBenefitAmount = 450.0)

        assertEquals(175.0, result.disregardedEarnings, 0.001)
        assertEquals(525.0, result.deductibleEarnings, 0.001)
        assertEquals(0.0, result.estimatedBenefitPayment, 0.001)
        assertTrue(result.isFullyReduced)
    }

    @Test
    fun weeklyBenefitAmountIsCappedAt450() {
        val result = EddCalculator.estimateWeeklyBenefit(grossWeeklyEarnings = 0.0, weeklyBenefitAmount = 600.0)

        assertEquals(450.0, result.weeklyBenefitAmount, 0.001)
        assertEquals(450.0, result.estimatedBenefitPayment, 0.001)
    }

    @Test
    fun estimateForBenefitWeekFiltersOnlyMatchingWeek() {
        val entries = listOf(
            EarningsEntity(id = 1L, tripCompletionTimestamp = 1L, grossAmount = 80.0, platformTag = PlatformTag.UBER_EATS, benefitWeekStart = "2026-12-20"),
            EarningsEntity(id = 2L, tripCompletionTimestamp = 2L, grossAmount = 120.0, platformTag = PlatformTag.DOORDASH, benefitWeekStart = "2026-12-20"),
            EarningsEntity(id = 3L, tripCompletionTimestamp = 3L, grossAmount = 500.0, platformTag = PlatformTag.LYFT, benefitWeekStart = "2026-12-13")
        )

        val result = EddCalculator.estimateForBenefitWeek("2026-12-20", entries, weeklyBenefitAmount = 450.0)

        assertEquals(200.0, result.grossWeeklyEarnings, 0.001)
        assertEquals(50.0, result.disregardedEarnings, 0.001)
        assertEquals(150.0, result.deductibleEarnings, 0.001)
        assertEquals(300.0, result.estimatedBenefitPayment, 0.001)
    }
}
