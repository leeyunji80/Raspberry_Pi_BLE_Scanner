package com.team8.soundwalk.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat

/** 폰의 현재 위치. [accuracyM] 은 오차 반경(m). */
data class Fix(val lat: Double, val lon: Double, val accuracyM: Float, val timeMs: Long)

/**
 * 걷는 속도를 최근 [window] 개 값의 이동평균으로 계산한다(SG-9). 순수 코드라 단위 테스트가 된다.
 * 위치에 속도가 있으면 그 값을, 없으면 직전 위치와의 거리/시간을 쓴다. [staleMs] 동안 새 위치가 없으면 모르는 값(null)이다.
 */
class SpeedEstimator(private val window: Int = 5, private val staleMs: Long = 10_000L) {
    private val samples = ArrayDeque<Float>()
    private var lastFix: Fix? = null
    private var lastAt = 0L

    fun add(fix: Fix, speedMps: Float?) {
        val prev = lastFix
        val v = speedMps ?: if (prev != null && fix.timeMs > prev.timeMs) {
            (Geo.distanceM(prev.lat, prev.lon, fix.lat, fix.lon) / ((fix.timeMs - prev.timeMs) / 1000.0)).toFloat()
        } else null
        lastFix = fix
        lastAt = fix.timeMs
        if (v == null || v.isNaN() || v < 0f || v > 10f) return // 10m/s 넘으면 걷기가 아니라 위치 튐
        samples.addLast(v)
        while (samples.size > window) samples.removeFirst()
    }

    fun speed(nowMs: Long): Float? = if (samples.isEmpty() || nowMs - lastAt > staleMs) null else samples.average().toFloat()
}

/**
 * 폰 GPS(없으면 네트워크) 위치를 2초 간격으로 받는다. 구글 플레이 서비스 없이 안드로이드 기본 위치 API 만 쓴다.
 * 걷는 중에만 [start] 하고 끝나면 [stop] 한다. 위치는 걷는 속도와 걷는 중 지도의 내 위치 점에만 쓰고 서버로 보내지 않는다.
 */
class LocationTracker(private val context: Context, private val onFix: (Fix, Float?) -> Unit) : LocationListener {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var active = false

    fun hasPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // hasPermission() 로 확인한 뒤에만 요청한다(SR-02).
    fun start() {
        if (active || manager == null || !hasPermission()) return
        active = true
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            runCatching {
                if (manager.isProviderEnabled(provider)) manager.requestLocationUpdates(provider, 2_000L, 0f, this, Looper.getMainLooper())
            }
        }
    }

    fun stop() {
        if (!active) return
        active = false
        runCatching { manager?.removeUpdates(this) }
    }

    override fun onLocationChanged(location: Location) {
        // 네트워크 위치는 오차가 커서 속도 계산에는 GPS 를 우선한다.
        val fix = Fix(location.latitude, location.longitude, if (location.hasAccuracy()) location.accuracy else 50f, System.currentTimeMillis())
        onFix(fix, if (location.hasSpeed()) location.speed else null)
    }
}
