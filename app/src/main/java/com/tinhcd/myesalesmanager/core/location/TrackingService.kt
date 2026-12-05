package com.tinhcd.myesalesmanager.core.location

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.tinhcd.myesalesmanager.MainActivity
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.AppStrings
import com.tinhcd.myesalesmanager.domain.model.TraceFix
import com.tinhcd.myesalesmanager.domain.repository.LocationTraceRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.OffsetDateTime
import javax.inject.Inject

/**
 * Records where the supervisor is while their own working day is open (the
 * legacy manager app's ServiceBackground), so the area manager above them sees
 * their day on the map the way they see their reps'.
 *
 * Foreground, with its own notification, so the manager can always see that
 * they are being located and why. The shell starts it when their day is open
 * and stops it when it is not; the server keeps nothing outside that window.
 */
@AndroidEntryPoint
class TrackingService : Service() {

    @Inject lateinit var location: LocationProvider

    @Inject lateinit var trace: LocationTraceRepository

    @Inject lateinit var strings: AppStrings

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var collecting: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTracking()
            return START_NOT_STICKY
        }
        if (!location.hasPermission()) {
            // Without location there is nothing to record; the shell asks again.
            stopSelf()
            return START_NOT_STICKY
        }
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
        )
        if (collecting == null) {
            collecting = scope.launch {
                // The day this trace belongs to. The server keeps only the fixes
                // between that day's clock-in and clock-out, and a day still open at
                // midnight is closed overnight by the database
                // (close_stale_work_days), so past midnight the trace would only
                // spend battery on fixes that are thrown away.
                val day = LocalDate.now()
                val intervalMs = trace.intervalSeconds() * 1000L
                trace.flush()
                // A fresh fix now, so the trace starts at clock-in rather than one
                // interval later.
                location.currentLocation()?.let { here ->
                    trace.record(
                        TraceFix(
                            recordedAt = OffsetDateTime.now().toString(),
                            lat = here.lat, lng = here.lng, accuracyM = here.accuracyM,
                            speedMps = null, batteryPct = batteryPct(),
                        ),
                    )
                    trace.flush()
                }
                location.updates(intervalMs)
                    .takeWhile { LocalDate.now() == day }
                    .collect { fix ->
                        trace.record(fix.copy(batteryPct = batteryPct()))
                        trace.flush()
                    }
                // Reached at the first fix past midnight, or when the updates end
                // because location was taken away: either way nothing is left to
                // record, and the notification should not go on saying otherwise.
                stopTracking()
            }
        }
        return START_STICKY
    }

    private fun stopTracking() {
        collecting?.cancel()
        collecting = null
        // One last try at what is still queued; the next day's start sends the rest.
        scope.launch {
            trace.flush()
            ServiceCompat.stopForeground(this@TrackingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun batteryPct(): Int? =
        (getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }

    private fun notification() = NotificationCompat.Builder(this, ensureChannel())
        .setSmallIcon(android.R.drawable.ic_menu_mylocation)
        .setContentTitle(strings(R.string.track_notif_title))
        .setContentText(strings(R.string.track_notif_text))
        .setOngoing(true)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        .build()

    private fun ensureChannel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, strings(R.string.track_channel), NotificationManager.IMPORTANCE_LOW).apply {
                        description = strings(R.string.track_channel_desc)
                    },
                )
            }
        }
        return CHANNEL_ID
    }

    companion object {
        private const val CHANNEL_ID = "tracking"
        private const val NOTIFICATION_ID = 4101
        private const val ACTION_STOP = "com.tinhcd.myesalesmanager.tracking.STOP"

        /**
         * Safe to call repeatedly: a running service keeps its one collection.
         *
         * Does nothing without location permission: a service started with
         * startForegroundService must reach startForeground within seconds or the
         * system kills the app, and a location-type service cannot without it.
         */
        fun start(context: Context) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            ContextCompat.startForegroundService(context, Intent(context, TrackingService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, TrackingService::class.java).setAction(ACTION_STOP))
        }
    }
}
