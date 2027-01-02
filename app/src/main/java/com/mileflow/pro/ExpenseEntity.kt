package com.mileflow.pro

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * IRS Schedule C deduction buckets used to keep Standard Mileage and Actual Expense
 * methods cleanly separated.
 */
enum class IrsBucket {
    /** Deductible under both Standard Mileage and Actual Expenses (e.g., phone, hot bags, supplies). */
    STANDALONE_DEDUCTIBLE,

    /** Deductible under both Standard Mileage and Actual Expenses (business tolls & parking). */
    TOLLS_AND_PARKING,

    /** Deductible only under Actual Expenses (e.g., fuel/charging, maintenance, tires, insurance, depreciation). */
    VEHICLE_OPERATING_ACTUAL
}

/**
 * Gig platform attribution tag for expenses and earnings.
 */
enum class PlatformTag(val displayName: String) {
    UBER_RIDES("Uber Rides"),
    UBER_EATS("Uber Eats"),
    UBER_DELIVERY("Uber Delivery"),
    LYFT("Lyft"),
    DOORDASH("DoorDash"),
    CUSTOM("Custom"),
    SHARED("Shared")
}

@Entity(tableName = "expenses")
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val amount: Double,
    val category: String,
    val irsBucket: IrsBucket,
    val vendor: String,
    val receiptUri: String? = null,
    val platformTag: PlatformTag
)
