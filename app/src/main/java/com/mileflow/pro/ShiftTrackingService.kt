package com.mileflow.pro

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Foreground location service using Android's native [LocationManager] to track
 * business or personal driving shifts without extra Play Services dependencies.
 *
 * Only miles recorded while in [ShiftMode.BUSINESS] are persisted into Room ([MileageLogEntity]).
 */
class ShiftTrackingService : Service(), LocationListener {

    private lateinit var locationManager: LocationManager
    // Runs only shift saves; never cancelled, so stopping the service can't drop miles.
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastValidLocation: Location? = null
    private var lastNotificationUpdateMs: Long = 0L
    private var lastNotificationMiles: Double = 0.0

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val modeName = intent.getStringExtra(EXTRA_MODE)
                val platformName = intent.getStringExtra(EXTRA_PLATFORM)
                val customName = intent.getStringExtra(EXTRA_CUSTOM_PLATFORM_NAME)
                val mode = modeName?.let { runCatching { ShiftMode.valueOf(it) }.getOrNull() }
                    ?: ShiftTrackingState.state.value.mode
                val platform = platformName?.let { runCatching { PlatformTag.valueOf(it) }.getOrNull() }
                    ?: ShiftTrackingState.state.value.platformTag
                startShift(mode, platform, customName)
            }

            ACTION_STOP -> stopAndSaveShift(startId)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopLocationUpdates()
        super.onDestroy()
    }

    private fun startShift(
        mode: ShiftMode,
        platformTag: PlatformTag,
        customPlatformName: String?
    ) {
        if (!hasLocationPermission()) {
            ShiftTrackingState.setStatusMessage("Precise location is required to track miles.")
            stopSelf()
            return
        }

        lastValidLocation = null
        val startedAtMillis = System.currentTimeMillis()
        ShiftTrackingState.startSession(
            mode = mode,
            platformTag = platformTag,
            startedAtMillis = startedAtMillis,
            customPlatformName = customPlatformName
        )
        shiftLog = if (mode == ShiftMode.BUSINESS) {
            newShiftLog(platformTag, startedAtMillis, customPlatformName)
        } else {
            null
        }

        val notification = buildNotification(ShiftTrackingState.state.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        requestLocationUpdates()
    }

    private fun newShiftLog(
        platformTag: PlatformTag,
        startedAtMillis: Long,
        customPlatformName: String?
    ): ShiftLog {
        val appContext = applicationContext
        return ShiftLog(
            platformTag = platformTag,
            startedAtMillis = startedAtMillis,
            customPlatformName = customPlatformName
        ) { entity ->
            AppDatabase.getInstance(appContext).mileageLogDao().insertLog(entity)
        }
    }

    private fun checkpointShift() {
        val log = shiftLog ?: return
        val miles = ShiftTrackingState.state.value.accumulatedMiles
        if (!log.checkpointDue(miles)) return
        saveScope.launch {
            try {
                log.save(miles)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to checkpoint shift", e)
            }
        }
    }

    private fun stopAndSaveShift(startId: Int) {
        stopLocationUpdates()
        val snapshot = ShiftTrackingState.state.value
        val miles = snapshot.accumulatedMiles
        val timestamp = snapshot.startedAtMillis ?: System.currentTimeMillis()

        if (snapshot.mode == ShiftMode.BUSINESS && miles >= ShiftLog.MIN_LOGGABLE_MILES) {
            val log = shiftLog ?: newShiftLog(snapshot.platformTag, timestamp, snapshot.customPlatformName)
            val endedAtMillis = System.currentTimeMillis()
            val savedLabel = snapshot.platformLabel
            ShiftTrackingState.finishSession(
                String.format(Locale.US, "Saving %.2f business mi…", miles)
            )
            saveScope.launch {
                val message = try {
                    log.save(miles, endedAtMillis = endedAtMillis)
                    String.format(
                        Locale.US,
                        "Saved %.2f business mi (%s).",
                        miles,
                        savedLabel
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to save shift", e)
                    String.format(Locale.US, "Could not save %.2f business mi.", miles)
                }
                if (!ShiftTrackingState.state.value.isTracking) {
                    ShiftTrackingState.setStatusMessage(message)
                }
                if (shiftLog === log) {
                    shiftLog = null
                }
                // With startId, this is a no-op if a new shift started during the save.
                stopSelf(startId)
            }
            return
        }

        shiftLog = null
        ShiftTrackingState.finishSession(
            if (snapshot.mode == ShiftMode.PERSONAL) {
                String.format(Locale.US, "Personal shift ended (%.2f mi excluded from IRS).", miles)
            } else {
                "Shift ended (< 0.01 mi recorded, nothing saved)."
            }
        )
        stopSelf(startId)
    }

    @SuppressLint("MissingPermission")
    private fun requestLocationUpdates() {
        if (!hasLocationPermission()) return

        val gpsEnabled = runCatching {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }.getOrDefault(false)

        val networkEnabled = runCatching {
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)

        if (gpsEnabled) {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                MIN_TIME_BETWEEN_UPDATES_MS,
                MIN_DISTANCE_METERS,
                this
            )
        }
        if (networkEnabled && !gpsEnabled) {
            locationManager.requestLocationUpdates(
                LocationManager.NETWORK_PROVIDER,
                MIN_TIME_BETWEEN_UPDATES_MS,
                MIN_DISTANCE_METERS,
                this
            )
        }

        if (!gpsEnabled && !networkEnabled) {
            ShiftTrackingState.setStatusMessage("No GPS provider enabled on this device.")
        }
    }

    private fun stopLocationUpdates() {
        runCatching { locationManager.removeUpdates(this) }
    }

    override fun onLocationChanged(location: Location) {
        if (location.hasAccuracy() && location.accuracy > MAX_ACCEPTABLE_ACCURACY_METERS) {
            return
        }

        val previous = lastValidLocation
        if (previous != null) {
            val deltaMeters = previous.distanceTo(location)
            if (deltaMeters >= MIN_DELTA_METERS) {
                val deltaMiles = deltaMeters / METERS_PER_MILE
                ShiftTrackingState.addDistanceMiles(deltaMiles, location.accuracy)
                lastValidLocation = location
                checkpointShift()
                val snapshot = ShiftTrackingState.state.value
                val now = System.currentTimeMillis()
                if (now - lastNotificationUpdateMs >= MIN_NOTIFICATION_UPDATE_INTERVAL_MS ||
                    snapshot.accumulatedMiles - lastNotificationMiles >= MIN_NOTIFICATION_UPDATE_MILES
                ) {
                    lastNotificationUpdateMs = now
                    lastNotificationMiles = snapshot.accumulatedMiles
                    updateNotification(snapshot)
                }
            }
        } else {
            lastValidLocation = location
        }
    }

    private fun hasLocationPermission(): Boolean {
        // Approximate fixes are never within MAX_ACCEPTABLE_ACCURACY_METERS, so they would record 0 miles.
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "GPS Shift Tracking",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows live mileage while a driving shift is active."
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(state: ShiftSessionState): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "${state.mode.displayName} shift active"
        val text = String.format(
            Locale.US,
            "%.2f mi recorded • %s",
            state.accumulatedMiles,
            state.platformLabel
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification(state: ShiftSessionState) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(state))
    }

    companion object {
        const val ACTION_START = "com.mileflow.pro.action.START_SHIFT"
        const val ACTION_STOP = "com.mileflow.pro.action.STOP_SHIFT"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_PLATFORM = "extra_platform"
        const val EXTRA_CUSTOM_PLATFORM_NAME = "extra_custom_platform_name"

        private const val TAG = "ShiftTrackingService"
        private const val CHANNEL_ID = "mileflow_shift_tracking"
        private const val NOTIFICATION_ID = 1001
        private const val MIN_TIME_BETWEEN_UPDATES_MS = 2_000L
        private const val MIN_DISTANCE_METERS = 5f
        private const val MIN_DELTA_METERS = 8f
        private const val MAX_ACCEPTABLE_ACCURACY_METERS = 50f
        private const val METERS_PER_MILE = 1_609.344
        private const val MIN_NOTIFICATION_UPDATE_INTERVAL_MS = 3_000L
        private const val MIN_NOTIFICATION_UPDATE_MILES = 0.05

        // Process-wide like ShiftTrackingState, so a recreated service keeps updating the same log.
        @Volatile
        private var shiftLog: ShiftLog? = null

        fun start(
            context: Context,
            mode: ShiftMode,
            platformTag: PlatformTag,
            customPlatformName: String? = null
        ) {
            val intent = Intent(context, ShiftTrackingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MODE, mode.name)
                putExtra(EXTRA_PLATFORM, platformTag.name)
                if (!customPlatformName.isNullOrBlank()) {
                    putExtra(EXTRA_CUSTOM_PLATFORM_NAME, customPlatformName.trim())
                }
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ShiftTrackingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
