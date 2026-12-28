package com.mileflow.pro

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * California EDD partial unemployment benefit reduction estimator using
 * Sunday–Saturday gross earnings.
 *
 * Rules:
 * - Weekly Benefit Amount (WBA) is capped at $450.00.
 * - If weekly gross earnings <= $100.00: the first $25.00 is disregarded.
 * - If weekly gross earnings > $100.00: the first 25% is disregarded.
 * - Remaining earnings are deducted dollar-for-dollar from WBA (floor $0.00).
 */
object EddCalculator {

    const val MAX_WEEKLY_BENEFIT_AMOUNT: Double = 450.0
    const val LOW_EARNINGS_THRESHOLD: Double = 100.0
    const val LOW_EARNINGS_DISREGARD: Double = 25.0
    const val HIGH_EARNINGS_DISREGARD_RATE: Double = 0.25

    data class EddEstimateResult(
        val weeklyBenefitAmount: Double,
        val grossWeeklyEarnings: Double,
        val disregardedEarnings: Double,
        val deductibleEarnings: Double,
        val estimatedBenefitPayment: Double,
        val isFullyReduced: Boolean
    )

    /**
     * Estimates the remaining California EDD weekly benefit payment given [grossWeeklyEarnings]
     * for a Sunday–Saturday benefit week and the claimant's [weeklyBenefitAmount].
     */
    fun estimateWeeklyBenefit(
        grossWeeklyEarnings: Double,
        weeklyBenefitAmount: Double = MAX_WEEKLY_BENEFIT_AMOUNT
    ): EddEstimateResult {
        val safeWba = roundCurrency(weeklyBenefitAmount.coerceIn(0.0, MAX_WEEKLY_BENEFIT_AMOUNT))
        val safeGross = roundCurrency(grossWeeklyEarnings.coerceAtLeast(0.0))

        val disregarded = when {
            safeGross <= 0.0 -> 0.0
            safeGross <= LOW_EARNINGS_THRESHOLD -> minOf(safeGross, LOW_EARNINGS_DISREGARD)
            else -> roundCurrency(safeGross * HIGH_EARNINGS_DISREGARD_RATE)
        }

        val deductible = roundCurrency((safeGross - disregarded).coerceAtLeast(0.0))
        val payment = roundCurrency((safeWba - deductible).coerceAtLeast(0.0))

        return EddEstimateResult(
            weeklyBenefitAmount = safeWba,
            grossWeeklyEarnings = safeGross,
            disregardedEarnings = disregarded,
            deductibleEarnings = deductible,
            estimatedBenefitPayment = payment,
            isFullyReduced = safeWba > 0.0 && payment == 0.0
        )
    }

    /**
     * Sums gross earnings from [earnings] entries belonging to the given Sunday–Saturday
     * [benefitWeekStart] (`yyyy-MM-dd`) and returns the EDD partial benefit estimate.
     */
    fun estimateForBenefitWeek(
        benefitWeekStart: String,
        earnings: List<EarningsEntity>,
        weeklyBenefitAmount: Double = MAX_WEEKLY_BENEFIT_AMOUNT
    ): EddEstimateResult {
        val weeklyGross = earnings
            .filter { it.benefitWeekStart == benefitWeekStart }
            .sumOf { it.grossAmount }
        return estimateWeeklyBenefit(
            grossWeeklyEarnings = weeklyGross,
            weeklyBenefitAmount = weeklyBenefitAmount
        )
    }

    private fun roundCurrency(value: Double): Double {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
    }
}
