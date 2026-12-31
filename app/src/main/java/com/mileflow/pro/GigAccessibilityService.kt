package com.mileflow.pro

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Lightweight, opt-in [AccessibilityService] that detects foreground switches into
 * Uber Driver, Lyft Driver, and DoorDash Dasher and forwards them to [GigDetectionState].
 *
 * Designed to avoid memory leaks and battery drain:
 * - Reacts only to [AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED].
 * - Never traverses view hierarchies or caches `rootInActiveWindow` (`canRetrieveWindowContent="false"`).
 * - Throttles repeated detections for the same platform with a cooldown window.
 */
class GigAccessibilityService : AccessibilityService() {

    private var lastReportedPlatform: PlatformTag? = null
    private var lastReportedElapsedMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return

        val platform = when (pkg) {
            UBER_DRIVER_PACKAGE -> uberPlatformFor(
                className = event.className?.toString().orEmpty(),
                current = ShiftTrackingState.state.value.platformTag
            )

            LYFT_DRIVER_PACKAGE -> PlatformTag.LYFT
            DOORDASH_DASHER_PACKAGE, DOORDASH_DASHER_ALT_PACKAGE -> PlatformTag.DOORDASH
            else -> return
        }

        val now = SystemClock.elapsedRealtime()
        if (platform == lastReportedPlatform && (now - lastReportedElapsedMs) < MIN_DETECTION_INTERVAL_MS) {
            return
        }

        lastReportedPlatform = platform
        lastReportedElapsedMs = now
        GigDetectionState.onPlatformDetected(
            platform = platform,
            summary = "${platform.displayName} active"
        )
    }

    override fun onInterrupt() {
        // Stateless service; nothing to tear down or hold across interrupts.
    }

    companion object {
        private const val UBER_DRIVER_PACKAGE = "com.ubercab.driver"
        private const val LYFT_DRIVER_PACKAGE = "com.lyft.android.driver"
        private const val DOORDASH_DASHER_PACKAGE = "com.dasher.android"
        private const val DOORDASH_DASHER_ALT_PACKAGE = "com.doordash.driverapp"
        private const val MIN_DETECTION_INTERVAL_MS = 10_000L

        /** A window name rarely says which Uber service is active, so keep a known Uber type. */
        internal fun uberPlatformFor(className: String, current: PlatformTag): PlatformTag {
            val hint = className.lowercase()
            return when {
                hint.contains("eats") -> PlatformTag.UBER_EATS
                hint.contains("delivery") || hint.contains("package") -> PlatformTag.UBER_DELIVERY
                current == PlatformTag.UBER_EATS || current == PlatformTag.UBER_DELIVERY -> current
                else -> PlatformTag.UBER_RIDES
            }
        }

        fun isEnabled(context: Context): Boolean {
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val target = "${context.packageName}/${GigAccessibilityService::class.java.name}"
            val shortTarget = "${context.packageName}/.${GigAccessibilityService::class.java.simpleName}"
            return enabledServices.contains(target) || enabledServices.contains(shortTarget)
        }
    }
}
