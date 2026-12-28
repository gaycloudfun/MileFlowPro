package com.mileflow.pro

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.ZoneId

/**
 * Gross platform earnings stored strictly separately from expenses.
 * Tagged with the Sunday–Saturday EDD benefit week start date (`yyyy-MM-dd`)
 * derived from [tripCompletionTimestamp].
 */
@Entity(
    tableName = "earnings",
    indices = [
        Index(value = ["benefitWeekStart"]),
        Index(value = ["tripCompletionTimestamp"])
    ]
)
data class EarningsEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val tripCompletionTimestamp: Long,
    val grossAmount: Double,
    val platformTag: PlatformTag,
    val benefitWeekStart: String,
    val notes: String? = null
) {
    companion object {
        fun fromTrip(
            tripCompletionTimestamp: Long,
            grossAmount: Double,
            platformTag: PlatformTag,
            notes: String? = null,
            zoneId: ZoneId = BenefitWeekHelper.CALIFORNIA_ZONE
        ): EarningsEntity {
            return EarningsEntity(
                tripCompletionTimestamp = tripCompletionTimestamp,
                grossAmount = grossAmount,
                platformTag = platformTag,
                benefitWeekStart = BenefitWeekHelper.getBenefitWeekStartIso(
                    timestampMillis = tripCompletionTimestamp,
                    zoneId = zoneId
                ),
                notes = notes
            )
        }
    }
}
