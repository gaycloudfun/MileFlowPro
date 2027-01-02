package com.mileflow.pro

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class TaxEngineTest {

    private val zone = BenefitWeekHelper.CALIFORNIA_ZONE

    @Test
    fun returnsSplit2026RatesAtBoundaryDates() {
        assertEquals(0.725, TaxEngine.get2026RateForDate(LocalDate.of(2026, 1, 1)), 0.0001)
        assertEquals(0.725, TaxEngine.get2026RateForDate(LocalDate.of(2026, 6, 30)), 0.0001)
        assertEquals(0.76, TaxEngine.get2026RateForDate(LocalDate.of(2026, 7, 1)), 0.0001)
        assertEquals(0.76, TaxEngine.get2026RateForDate(LocalDate.of(2026, 12, 31)), 0.0001)
    }

    @Test
    fun timestampLookupUsesCaliforniaTimeZone() {
        val lateJune30 = ZonedDateTime.of(2026, 6, 30, 23, 30, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        val earlyJuly1 = ZonedDateTime.of(2026, 7, 1, 0, 15, 0, 0, zone)
            .toInstant()
            .toEpochMilli()

        assertEquals(0.725, TaxEngine.get2026RateForTimestamp(lateJune30, zone), 0.0001)
        assertEquals(0.76, TaxEngine.get2026RateForTimestamp(earlyJuly1, zone), 0.0001)
    }

    @Test
    fun standardMileageWinsWhenMileageExceedsVehicleActualExpenses() {
        val expenses = listOf(
            ExpenseEntity(timestamp = 1L, amount = 100.0, category = "Phone", irsBucket = IrsBucket.STANDALONE_DEDUCTIBLE, vendor = "Carrier", platformTag = PlatformTag.SHARED),
            ExpenseEntity(timestamp = 2L, amount = 50.0, category = "Bridge Toll", irsBucket = IrsBucket.TOLLS_AND_PARKING, vendor = "FasTrak", platformTag = PlatformTag.UBER_RIDES),
            ExpenseEntity(timestamp = 3L, amount = 400.0, category = "Charging", irsBucket = IrsBucket.VEHICLE_OPERATING_ACTUAL, vendor = "EVgo", platformTag = PlatformTag.SHARED)
        )

        val result = TaxEngine.compareMethods(h1Miles = 1000.0, h2Miles = 500.0, expenses = expenses)

        assertEquals(725.0, result.h1MileageDeduction, 0.001)
        assertEquals(380.0, result.h2MileageDeduction, 0.001)
        assertEquals(1105.0, result.totalMileageRateDeduction, 0.001)
        assertEquals(100.0, result.standaloneDeductible, 0.001)
        assertEquals(50.0, result.tollsAndParking, 0.001)
        assertEquals(400.0, result.vehicleOperatingActual, 0.001)
        assertEquals(1255.0, result.standardMethodTotal, 0.001)
        assertEquals(550.0, result.actualMethodTotal, 0.001)
        assertEquals(TaxEngine.DeductionMethod.STANDARD_MILEAGE, result.recommendedMethod)
        assertEquals(705.0, result.advantageAmount, 0.001)
    }

    @Test
    fun actualExpensesWinWhenVehicleActualCostsExceedMileage() {
        val expenses = listOf(
            ExpenseEntity(timestamp = 1L, amount = 250.0, category = "Hot Bag", irsBucket = IrsBucket.STANDALONE_DEDUCTIBLE, vendor = "Store", platformTag = PlatformTag.DOORDASH),
            ExpenseEntity(timestamp = 2L, amount = 75.0, category = "Parking", irsBucket = IrsBucket.TOLLS_AND_PARKING, vendor = "Garage", platformTag = PlatformTag.LYFT),
            ExpenseEntity(timestamp = 3L, amount = 900.0, category = "Tires & Service", irsBucket = IrsBucket.VEHICLE_OPERATING_ACTUAL, vendor = "Tire Shop", platformTag = PlatformTag.SHARED)
        )

        val result = TaxEngine.compareMethods(h1Miles = 200.0, h2Miles = 100.0, expenses = expenses)

        assertEquals(546.0, result.standardMethodTotal, 0.001)
        assertEquals(1225.0, result.actualMethodTotal, 0.001)
        assertEquals(TaxEngine.DeductionMethod.ACTUAL_EXPENSES, result.recommendedMethod)
        assertEquals(679.0, result.advantageAmount, 0.001)
    }

    @Test
    fun computes2027StandardMileageAtSeventySixPointFiveCents() {
        val expenses = listOf(
            ExpenseEntity(timestamp = 1L, amount = 20.0, category = "Toll", irsBucket = IrsBucket.TOLLS_AND_PARKING, vendor = "FasTrak", platformTag = PlatformTag.LYFT)
        )

        val result = TaxEngine.compareMethods2027(miles = 100.0, expenses = expenses)

        assertEquals(76.50, result.totalMileageRateDeduction, 0.001)
        assertEquals(96.50, result.standardMethodTotal, 0.001)
        assertEquals(20.0, result.actualMethodTotal, 0.001)
        assertEquals(TaxEngine.DeductionMethod.STANDARD_MILEAGE, result.recommendedMethod)
        assertEquals(76.50, result.advantageAmount, 0.001)
    }
}
