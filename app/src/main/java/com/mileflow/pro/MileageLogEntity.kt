package com.mileflow.pro

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.ZoneId

enum class MileagePeriod {
    /** Jan 1 – Jun 30, 2026 ($0.725/mi) */
    H1_2026,

    /** Jul 1 – Dec 31, 2026 ($0.76/mi) */
    H2_2026,

    /** Any other year: kept in the log but not counted in 2026 totals. */
    OUTSIDE_2026
}

/**
 * Individual business mileage log entry auto-classified into the 2026 H1 or H2 IRS rate period.
 */
@Entity(
    tableName = "mileage_logs",
    indices = [
        Index(value = ["period"]),
        Index(value = ["timestamp"])
    ]
)
data class MileageLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val miles: Double,
    val period: MileagePeriod,
    val platformTag: PlatformTag,
    val notes: String? = null,
    val endedAtMillis: Long? = null
) {
    companion object {
        fun fromTrip(
            miles: Double,
            platformTag: PlatformTag,
            timestampMillis: Long = System.currentTimeMillis(),
            notes: String? = null,
            zoneId: ZoneId = BenefitWeekHelper.CALIFORNIA_ZONE,
            endedAtMillis: Long? = null
        ): MileageLogEntity {
            val localDate = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()
            val period = when {
                !TaxEngine.isIn2026(timestampMillis, zoneId) -> MileagePeriod.OUTSIDE_2026
                !localDate.isAfter(TaxEngine.H1_END_DATE_2026) -> MileagePeriod.H1_2026
                else -> MileagePeriod.H2_2026
            }
            return MileageLogEntity(
                timestamp = timestampMillis,
                miles = miles.coerceAtLeast(0.0),
                period = period,
                platformTag = platformTag,
                notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                endedAtMillis = endedAtMillis
            )
        }
    }
}
