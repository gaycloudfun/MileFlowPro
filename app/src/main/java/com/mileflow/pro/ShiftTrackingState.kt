package com.mileflow.pro

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ShiftMode(val displayName: String) {
    /** Miles logged during Business mode are saved to Room and count toward IRS deductions. */
    BUSINESS("Business"),

    /** Miles driven during Personal mode are tracked live for visibility but never saved as IRS deductions. */
    PERSONAL("Personal")
}

data class ShiftSessionState(
    val isTracking: Boolean = false,
    val mode: ShiftMode = ShiftMode.BUSINESS,
    val platformTag: PlatformTag = PlatformTag.SHARED,
    /** User-entered label when [platformTag] is [PlatformTag.CUSTOM]. */
    val customPlatformName: String? = null,
    /** Set by a manual pick; detection leaves the platform alone until a shift starts. */
    val platformPickedManually: Boolean = false,
    val accumulatedMiles: Double = 0.0,
    val startedAtMillis: Long? = null,
    val lastAccuracyMeters: Float? = null,
    val statusMessage: String? = null
) {
    /** Label used in UI, notifications, and saved notes for this shift's platform. */
    val platformLabel: String
        get() = if (platformTag == PlatformTag.CUSTOM && !customPlatformName.isNullOrBlank()) {
            customPlatformName.trim()
        } else {
            platformTag.displayName
        }
}

/**
 * Shared in-process state holder bridging [ShiftTrackingService] and the Compose UI.
 */
object ShiftTrackingState {
    private val _state = MutableStateFlow(ShiftSessionState())
    val state: StateFlow<ShiftSessionState> = _state.asStateFlow()

    fun setMode(mode: ShiftMode) {
        _state.update { it.copy(mode = mode) }
    }

    fun setPlatformTag(platformTag: PlatformTag) {
        _state.update { it.copy(platformTag = platformTag, platformPickedManually = true) }
    }

    /** Preselects a detected platform while idle, unless the user already picked one. */
    fun suggestPlatformTag(platformTag: PlatformTag) {
        _state.update {
            if (it.isTracking || it.platformPickedManually) it else it.copy(platformTag = platformTag)
        }
    }

    fun startSession(
        mode: ShiftMode,
        platformTag: PlatformTag,
        startedAtMillis: Long,
        customPlatformName: String? = null
    ) {
        val cleanCustom = customPlatformName?.trim()?.takeIf { it.isNotEmpty() }
        val label = if (platformTag == PlatformTag.CUSTOM && cleanCustom != null) {
            cleanCustom
        } else {
            platformTag.displayName
        }
        _state.value = ShiftSessionState(
            isTracking = true,
            mode = mode,
            platformTag = platformTag,
            customPlatformName = cleanCustom,
            accumulatedMiles = 0.0,
            startedAtMillis = startedAtMillis,
            lastAccuracyMeters = null,
            statusMessage = if (mode == ShiftMode.BUSINESS) {
                "Tracking business miles ($label)"
            } else {
                "Personal mode — excluded from IRS deductions"
            }
        )
    }

    fun addDistanceMiles(deltaMiles: Double, accuracyMeters: Float) {
        _state.update { current ->
            if (!current.isTracking) return@update current
            current.copy(
                accumulatedMiles = current.accumulatedMiles + deltaMiles,
                lastAccuracyMeters = accuracyMeters
            )
        }
    }

    fun finishSession(savedMessage: String?) {
        _state.update { current ->
            current.copy(
                isTracking = false,
                customPlatformName = null,
                accumulatedMiles = 0.0,
                startedAtMillis = null,
                lastAccuracyMeters = null,
                statusMessage = savedMessage
            )
        }
    }

    fun setStatusMessage(message: String?) {
        _state.update { it.copy(statusMessage = message) }
    }
}
