package com.mileflow.pro

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Single-row Room table storing persisted user preferences and manual mileage baselines
 * so values survive app restarts.
 */
@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey
    val id: Int = SINGLETON_ID,
    val weeklyBenefitAmount: Double = EddCalculator.MAX_WEEKLY_BENEFIT_AMOUNT,
    val manualH1Miles: Double = 0.0,
    val manualH2Miles: Double = 0.0
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}
