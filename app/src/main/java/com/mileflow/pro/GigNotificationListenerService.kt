package com.mileflow.pro

import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class GigDetectionStatus(
    val lastDetectedPlatform: PlatformTag? = null,
    val lastDetectedAtMillis: Long? = null,
    val lastSummary: String? = null
)

object GigDetectionState {
    private val _status = MutableStateFlow(GigDetectionStatus())
    val status: StateFlow<GigDetectionStatus> = _status.asStateFlow()

    fun onPlatformDetected(platform: PlatformTag, summary: String?) {
        _status.update {
            GigDetectionStatus(
                lastDetectedPlatform = platform,
                lastDetectedAtMillis = System.currentTimeMillis(),
                lastSummary = summary
            )
        }
        // Keep the shift tracker's selected platform ready when idle.
        if (!ShiftTrackingState.state.value.isTracking) {
            ShiftTrackingState.setPlatformTag(platform)
        }
    }

    fun isNotificationAccessEnabled(context: Context): Boolean {
        val enabledListeners = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        return enabledListeners.contains(context.packageName)
    }
}

/**
 * Opt-in [NotificationListenerService] that detects active gig-app notifications
 * from Uber Driver, Lyft Driver, and DoorDash Dasher and updates [GigDetectionState].
 */
class GigNotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        val pkg = notification.packageName ?: return
        val extras = notification.notification?.extras
        val title = extras?.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras?.getCharSequence("android.text")?.toString().orEmpty()
        val combined = "$title $text".lowercase()

        val platform = when {
            pkg == UBER_DRIVER_PACKAGE -> {
                when {
                    combined.contains("eats") -> PlatformTag.UBER_EATS
                    combined.contains("delivery") || combined.contains("package") -> PlatformTag.UBER_DELIVERY
                    else -> PlatformTag.UBER_RIDES
                }
            }

            pkg == LYFT_DRIVER_PACKAGE -> PlatformTag.LYFT

            pkg == DOORDASH_DASHER_PACKAGE || pkg == DOORDASH_DASHER_ALT_PACKAGE -> PlatformTag.DOORDASH

            else -> null
        } ?: return

        GigDetectionState.onPlatformDetected(
            platform = platform,
            summary = title.ifBlank { platform.displayName }
        )
    }

    companion object {
        private const val UBER_DRIVER_PACKAGE = "com.ubercab.driver"
        private const val LYFT_DRIVER_PACKAGE = "com.lyft.android.driver"
        private const val DOORDASH_DASHER_PACKAGE = "com.dasher.android"
        private const val DOORDASH_DASHER_ALT_PACKAGE = "com.doordash.driverapp"
    }
}
