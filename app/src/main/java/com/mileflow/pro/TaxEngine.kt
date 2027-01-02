package com.mileflow.pro

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId

/**
 * IRS standard mileage rate calculator comparing Standard Mileage vs. Actual Expenses
 * for tax years 2026 and 2027.
 *
 * 2026 split rates:
 * - Jan 1 – Jun 30, 2026: $0.725 per business mile
 * - Jul 1 – Dec 31, 2026: $0.76 per business mile
 *
 * 2027 rate (IRS Notice 2027-2, IR-2026-155):
 * - Jan 1 – Dec 31, 2027: $0.765 per business mile
 */
object TaxEngine {

    const val RATE_2026_H1_PER_MILE: Double = 0.725
    const val RATE_2026_H2_PER_MILE: Double = 0.76
    const val RATE_2027_PER_MILE: Double = 0.765

    val H1_END_DATE_2026: LocalDate = LocalDate.of(2026, Month.JUNE, 30)

    enum class DeductionMethod {
        STANDARD_MILEAGE,
        ACTUAL_EXPENSES
    }

    data class TaxComparisonResult(
        val h1Miles: Double,
        val h2Miles: Double,
        val totalMiles: Double,
        val h1MileageDeduction: Double,
        val h2MileageDeduction: Double,
        val totalMileageRateDeduction: Double,
        val standaloneDeductible: Double,
        val tollsAndParking: Double,
        val vehicleOperatingActual: Double,
        val standardMethodTotal: Double,
        val actualMethodTotal: Double,
        val recommendedMethod: DeductionMethod,
        val advantageAmount: Double
    )

    /** True when [timestampMillis] falls in the given tax [year] in [zoneId]. */
    fun isInYear(
        timestampMillis: Long,
        year: Int,
        zoneId: ZoneId = BenefitWeekHelper.CALIFORNIA_ZONE
    ): Boolean = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).year == year

    /** True when [timestampMillis] falls in tax year 2026. */
    fun isIn2026(
        timestampMillis: Long,
        zoneId: ZoneId = BenefitWeekHelper.CALIFORNIA_ZONE
    ): Boolean = isInYear(timestampMillis, 2026, zoneId)

    /** True when [timestampMillis] falls in tax year 2027. */
    fun isIn2027(
        timestampMillis: Long,
        zoneId: ZoneId = BenefitWeekHelper.CALIFORNIA_ZONE
    ): Boolean = isInYear(timestampMillis, 2027, zoneId)

    /**
     * Returns the 2026 IRS business mileage rate for the given [date].
     */
    fun get2026RateForDate(date: LocalDate): Double {
        return if (!date.isAfter(H1_END_DATE_2026)) {
            RATE_2026_H1_PER_MILE
        } else {
            RATE_2026_H2_PER_MILE
        }
    }

    /**
     * Returns the 2026 IRS business mileage rate for the given [timestampMillis].
     */
    fun get2026RateForTimestamp(
        timestampMillis: Long,
        zoneId: ZoneId = BenefitWeekHelper.CALIFORNIA_ZONE
    ): Double {
        val date = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()
        return get2026RateForDate(date)
    }

    /**
     * Compares Standard Mileage against Actual Expenses for 2026 using categorized [expenses].
     *
     * - Standard Mileage = (H1 miles * $0.725) + (H2 miles * $0.76) + STANDALONE_DEDUCTIBLE + TOLLS_AND_PARKING
     * - Actual Expenses  = VEHICLE_OPERATING_ACTUAL + STANDALONE_DEDUCTIBLE + TOLLS_AND_PARKING
     */
    fun compareMethods(
        h1Miles: Double,
        h2Miles: Double,
        expenses: List<ExpenseEntity>
    ): TaxComparisonResult {
        val safeH1Miles = h1Miles.coerceAtLeast(0.0)
        val safeH2Miles = h2Miles.coerceAtLeast(0.0)
        val h1Deduction = roundCurrency(safeH1Miles * RATE_2026_H1_PER_MILE)
        val h2Deduction = roundCurrency(safeH2Miles * RATE_2026_H2_PER_MILE)
        return buildComparisonResult(
            h1Miles = safeH1Miles,
            h2Miles = safeH2Miles,
            h1Deduction = h1Deduction,
            h2Deduction = h2Deduction,
            expenses = expenses
        )
    }

    /**
     * Compares Standard Mileage against Actual Expenses for 2027 using categorized [expenses].
     *
     * - Standard Mileage = (miles * $0.765) + STANDALONE_DEDUCTIBLE + TOLLS_AND_PARKING
     * - Actual Expenses  = VEHICLE_OPERATING_ACTUAL + STANDALONE_DEDUCTIBLE + TOLLS_AND_PARKING
     */
    fun compareMethods2027(
        miles: Double,
        expenses: List<ExpenseEntity>
    ): TaxComparisonResult {
        val safeMiles = miles.coerceAtLeast(0.0)
        val deduction = roundCurrency(safeMiles * RATE_2027_PER_MILE)
        return buildComparisonResult(
            h1Miles = safeMiles,
            h2Miles = 0.0,
            h1Deduction = deduction,
            h2Deduction = 0.0,
            expenses = expenses
        )
    }

    private fun buildComparisonResult(
        h1Miles: Double,
        h2Miles: Double,
        h1Deduction: Double,
        h2Deduction: Double,
        expenses: List<ExpenseEntity>
    ): TaxComparisonResult {
        val totalMiles = h1Miles + h2Miles
        val totalMileageDeduction = roundCurrency(h1Deduction + h2Deduction)

        var standalone = 0.0
        var tollsAndParking = 0.0
        var vehicleActual = 0.0

        for (expense in expenses) {
            when (expense.irsBucket) {
                IrsBucket.STANDALONE_DEDUCTIBLE -> standalone += expense.amount
                IrsBucket.TOLLS_AND_PARKING -> tollsAndParking += expense.amount
                IrsBucket.VEHICLE_OPERATING_ACTUAL -> vehicleActual += expense.amount
            }
        }

        val standaloneTotal = roundCurrency(standalone)
        val tollsAndParkingTotal = roundCurrency(tollsAndParking)
        val vehicleActualTotal = roundCurrency(vehicleActual)

        val standardTotal = roundCurrency(totalMileageDeduction + standaloneTotal + tollsAndParkingTotal)
        val actualTotal = roundCurrency(vehicleActualTotal + standaloneTotal + tollsAndParkingTotal)

        val recommended = if (standardTotal >= actualTotal) {
            DeductionMethod.STANDARD_MILEAGE
        } else {
            DeductionMethod.ACTUAL_EXPENSES
        }
        val advantage = roundCurrency(kotlin.math.abs(standardTotal - actualTotal))

        return TaxComparisonResult(
            h1Miles = h1Miles,
            h2Miles = h2Miles,
            totalMiles = totalMiles,
            h1MileageDeduction = h1Deduction,
            h2MileageDeduction = h2Deduction,
            totalMileageRateDeduction = totalMileageDeduction,
            standaloneDeductible = standaloneTotal,
            tollsAndParking = tollsAndParkingTotal,
            vehicleOperatingActual = vehicleActualTotal,
            standardMethodTotal = standardTotal,
            actualMethodTotal = actualTotal,
            recommendedMethod = recommended,
            advantageAmount = advantage
        )
    }

    private fun roundCurrency(value: Double): Double {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
    }
}
