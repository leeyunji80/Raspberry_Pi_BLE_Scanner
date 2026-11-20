package com.team8.soundwalk.ble

/** 센서별 RSSI 지수이동평균(EMA). RSSI 는 잡음이 커서 반드시 평활화해서 쓴다. */
class RssiFilter(private val alpha: Float = 0.3f) {
    private val values = HashMap<String, Float>()

    fun update(sensorId: String, rssi: Int): Float {
        val prev = values[sensorId]
        val next = if (prev == null) rssi.toFloat() else prev + alpha * (rssi - prev)
        values[sensorId] = next
        return next
    }

    fun get(sensorId: String): Float? = values[sensorId]

    fun reset() = values.clear()
}
