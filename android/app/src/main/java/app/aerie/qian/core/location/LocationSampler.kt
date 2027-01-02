// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.location

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.Intent
import android.content.IntentFilter
import android.location.Criteria
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Looper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 一次性定位采样：供拍照位置标记与常用地点添加使用；不使用 Google Play 服务。 */
object LocationSampler {
    private const val FRESH_MS = 300_000L
    private const val WAIT_MS = 3_000L

    fun batteryPct(context: Context): Int = runCatching {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        if (level >= 0 && scale > 0) level * 100 / scale else -1
    }.getOrDefault(-1)

    fun of(location: Location, context: Context): LocationSample = LocationSample(
        lat = location.latitude,
        lon = location.longitude,
        accuracyM = location.accuracy,
        batteryPct = batteryPct(context),
        recordedAt = location.time,
    )

    /** 取最近一次定位，必要时等待单Fix；需在后台线程调用，不阻塞界面。 */
    fun currentOnce(context: Context): LocationSample? {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine != PackageManager.PERMISSION_GRANTED && coarse != PackageManager.PERMISSION_GRANTED) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val fresh = runCatching {
            manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
        }.getOrNull()
        if (fresh != null && System.currentTimeMillis() - fresh.time < FRESH_MS) {
            return of(fresh, context)
        }
        val latch = CountDownLatch(1)
        var found: Location? = null
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                found = location
                latch.countDown()
            }

            override fun onProviderDisabled(provider: String) = latch.countDown()
            override fun onProviderEnabled(provider: String) = Unit
            @Deprecated("Required by Android API 26")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        val criteria = Criteria().apply {
            accuracy = Criteria.ACCURACY_COARSE
            powerRequirement = Criteria.POWER_LOW
        }
        return try {
            manager.requestSingleUpdate(criteria, listener, Looper.getMainLooper())
            if (latch.await(WAIT_MS, TimeUnit.MILLISECONDS)) found?.let { of(it, context) } else null
        } catch (_: SecurityException) {
            null
        } finally {
            runCatching { manager.removeUpdates(listener) }
        }
    }
}
