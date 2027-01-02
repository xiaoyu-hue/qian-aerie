// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.location

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Criteria
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.aerie.qian.AerieApp
import app.aerie.qian.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** 位置共享前台服务：仅在配对、共享开启、未暂停、非免打扰且有权限时运行，默认 60 秒采样一次。 */
class LocationShareService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val container get() = (application as AerieApp).container

    private var pendingListener: LocationListener? = null

    private val tick = object : Runnable {
        override fun run() {
            if (!container.location.shouldRun(LocationPermissions.granted(this@LocationShareService))) {
                stopSelf()
                return
            }
            sampleOnce()
            handler.postDelayed(this, INTERVAL_MS)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, notification())
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        cancelPending()
        scope.cancel()
        super.onDestroy()
    }

    /** 调用前由 tick 的 shouldRun(LocationPermissions.granted) 保证定位权限已授予。 */
    @SuppressLint("MissingPermission")
    private fun sampleOnce() {
        val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        val last = runCatching {
            manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
        }.getOrNull()
        if (last != null && System.currentTimeMillis() - last.time < INTERVAL_MS) {
            report(last)
            return
        }
        val criteria = Criteria().apply {
            accuracy = Criteria.ACCURACY_COARSE
            powerRequirement = Criteria.POWER_LOW
        }
        cancelPending()
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                cancelPending()
                report(location)
            }

            override fun onProviderDisabled(provider: String) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            @Deprecated("Required by Android API 26")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
        }
        pendingListener = listener
        runCatching {
            manager.requestSingleUpdate(criteria, listener, Looper.getMainLooper())
        }.onFailure { cancelPending() }
    }

    private fun cancelPending() {
        pendingListener?.let { listener ->
            runCatching {
                (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(listener)
            }
        }
        pendingListener = null
    }

    private fun report(location: Location) {
        val sample = LocationSampler.of(location, this@LocationShareService)
        scope.launch {
            val payload = runCatching {
                container.location.report(sample, LocationPermissions.granted(this@LocationShareService))
            }.getOrNull()
            if (payload == null && !container.location.enabled) stopSelf()
        }
    }

    private fun notification(): Notification {
        val channelId = "aerie_location_share"
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    getString(R.string.location_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { setShowBadge(false) },
            )
        }
        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(getString(R.string.location_service_title))
            .setContentText(getString(R.string.location_service_note))
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    /** 由容器在配对/免打扰/权限变化时调用，保证服务状态与共享开关一致。 */
    companion object {
        const val INTERVAL_MS = 60_000L
        private const val NOTIFICATION_ID = 2027

        fun sync(context: Context, shouldRun: Boolean) {
            if (shouldRun) {
                ContextCompat.startForegroundService(context, Intent(context, LocationShareService::class.java))
            } else {
                context.stopService(Intent(context, LocationShareService::class.java))
            }
        }
    }
}
