package com.mileflow.pro

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Saves one business shift as a single mileage log that is updated in place as miles accumulate. */
class ShiftLog(
    private val platformTag: PlatformTag,
    private val startedAtMillis: Long,
    private val customPlatformName: String? = null,
    private val insert: suspend (MileageLogEntity) -> Long
) {
    private val mutex = Mutex()
    private var logId = 0L
    private var savedMiles = 0.0
    private var checkpointMiles = 0.0

    /** True when enough new miles accrued to checkpoint. Call from one thread only. */
    fun checkpointDue(miles: Double): Boolean {
        val step = if (checkpointMiles == 0.0) MIN_LOGGABLE_MILES else CHECKPOINT_MILES
        if (miles - checkpointMiles < step) return false
        checkpointMiles = miles
        return true
    }

    suspend fun save(miles: Double, endedAtMillis: Long? = null) = mutex.withLock {
        // Saves run concurrently, so a late checkpoint must not overwrite a newer total.
        // Still allow the final stop save through when endedAtMillis is newly provided.
        val isFinalWrite = endedAtMillis != null
        if (miles < savedMiles || (miles == savedMiles && !isFinalWrite)) return@withLock
        val label = if (platformTag == PlatformTag.CUSTOM && !customPlatformName.isNullOrBlank()) {
            customPlatformName.trim()
        } else {
            platformTag.displayName
        }
        val id = insert(
            MileageLogEntity.fromTrip(
                miles = miles,
                platformTag = platformTag,
                timestampMillis = startedAtMillis,
                notes = "GPS shift ($label)",
                endedAtMillis = endedAtMillis
            ).copy(id = logId)
        )
        logId = id
        savedMiles = miles
    }

    companion object {
        const val MIN_LOGGABLE_MILES = 0.01
        private const val CHECKPOINT_MILES = 0.1
    }
}
