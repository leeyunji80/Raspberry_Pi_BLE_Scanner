package com.team8.soundwalk.data

import com.team8.soundwalk.mock.MAP_H
import com.team8.soundwalk.mock.MAP_W
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    private const val EARTH_M = 6_371_000.0

    /** 두 지점 사이의 거리(m). 하버사인 공식. */
    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_M * atan2(sqrt(a), sqrt(1 - a))
    }
}

/**
 * 위도·경도 → 지도 그림(358×272) 좌표. 센서 위치 전체가 화면에 꽉 차도록 맞춘다.
 * 위도 1도와 경도 1도의 길이가 다르므로 경도에 cos(위도)를 곱해 모양을 보존한다.
 * 센서 점과 내 위치 점이 같은 변환을 쓰므로, 센서 옆에 서면 점이 센서 위에 겹친다.
 */
class MapProjection(private val minLat: Double, private val maxLat: Double, private val minLon: Double, maxLon: Double, pad: Float = 26f) {
    private val kx = cos(Math.toRadians((minLat + maxLat) / 2))
    private val scale: Double
    private val offX: Double
    private val offY: Double

    init {
        val w = max(1e-9, (maxLon - minLon) * kx)
        val h = max(1e-9, maxLat - minLat)
        scale = min((MAP_W - 2 * pad) / w, (MAP_H - 2 * pad) / h)
        offX = (MAP_W - w * scale) / 2
        offY = (MAP_H - h * scale) / 2
    }

    fun x(lon: Double): Float = (offX + (lon - minLon) * kx * scale).toFloat()
    fun y(lat: Double): Float = (offY + (maxLat - lat) * scale).toFloat()

    /** 지도 그림의 1칸이 실제 몇 m 인지 */
    val metersPerUnit: Double get() = 111_320.0 / scale

    companion object {
        fun fit(points: Collection<Pair<Double, Double>>, pad: Float = 26f): MapProjection? {
            if (points.isEmpty()) return null
            return MapProjection(
                points.minOf { it.first }, points.maxOf { it.first },
                points.minOf { it.second }, points.maxOf { it.second }, pad,
            )
        }
    }
}
