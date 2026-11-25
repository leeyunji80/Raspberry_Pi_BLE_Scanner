package com.team8.soundwalk.preprocess

/**
 * 음악 입력 평활화(DP-3): 센서별로 최근 [window] 개 유효값의 이동평균. 같은 측정(같은 시각)은 한 번만 센다.
 * 화면 표시와 업로드에는 원시값을 그대로 쓰고, 이 값은 음악에만 쓴다.
 */
class InputSmoother(private val window: Int = 5) {
    private class Box(val at: ArrayDeque<Long> = ArrayDeque(), val temp: ArrayDeque<Float> = ArrayDeque(), val co2: ArrayDeque<Int> = ArrayDeque())
    private val boxes = HashMap<String, Box>()

    fun add(id: String, atMs: Long, temp: Float?, co2: Int?) {
        val b = boxes.getOrPut(id) { Box() }
        if (atMs in b.at) return
        b.at.addLast(atMs); while (b.at.size > window * 2) b.at.removeFirst()
        if (Preprocessor.validTemp(temp)) { b.temp.addLast(temp!!); while (b.temp.size > window) b.temp.removeFirst() }
        if (Preprocessor.validEco2(co2)) { b.co2.addLast(co2!!); while (b.co2.size > window) b.co2.removeFirst() }
    }

    fun temp(id: String): Float? = boxes[id]?.temp?.takeIf { it.isNotEmpty() }?.average()?.toFloat()
    fun co2(id: String): Int? = boxes[id]?.co2?.takeIf { it.isNotEmpty() }?.average()?.toInt()
    fun clear() = boxes.clear()
}

/** 전처리(DP-1~DP-7). 앱과 분리된 순수 함수라 단위 테스트가 쉽다. */
object Preprocessor {
    const val TEMP_MIN = -20f
    const val TEMP_MAX = 70f
    const val ECO2_MIN = 400
    const val ECO2_MAX = 10_000
    private const val DAY_MS = 24 * 3_600_000L

    /**
     * 센서 공통 편향(FR-PRE-02, 고정 보정). 7주차 수업 자료: 캠퍼스 센서는 함체 발열로 기상청보다 약 +7℃ 높게 잰다
     * (밤 +6.5~7℃, 낮 최대 +9.9℃). 2026-11-25 현장에서도 센서 12℃ / 기상청 청주 4℃ 로 같은 경향이었다.
     * 센서별 보정표(밤 0~6시 평균 − 기상청)는 추후 과제이며, 그때 이 값을 센서별 값으로 바꾼다.
     */
    const val SENSOR_BIAS_C = 7f

    /** 센서 측정값 → 실제 기온 추정. 화면 표시와 음악 음역에 쓴다. 업로드에는 원시값을 그대로 보낸다. */
    fun actualTemp(raw: Float): Float = raw - SENSOR_BIAS_C

    /** FR-PRE-01 범위 검사. 센서 편향(+7℃)을 포함한 원시값 기준. */
    fun validTemp(t: Float?) = t != null && t in TEMP_MIN..TEMP_MAX
    fun validEco2(c: Int?) = c != null && c in ECO2_MIN..ECO2_MAX

    /** FR-PRE-04 패킷 시각이 폰 시각과 24시간 넘게 다르면 수신 시각을 쓴다. 결과는 epoch ms. */
    fun sanitizeTime(measuredAtMs: Long, nowMs: Long): Long =
        if (measuredAtMs <= 0 || kotlin.math.abs(nowMs - measuredAtMs) > DAY_MS) nowMs else measuredAtMs

    /** FR-PRE-02 센서별 오프셋 보정. 표에 없으면 0. */
    fun calibrate(temp: Float, offset: Float = 0f) = temp - offset

    /** FR-PRE-03 직전 값들의 중앙값에서 [limit]℃ 넘게 벗어나면 스파이크. 값이 3개 미만이면 판단하지 않는다. */
    fun isSpike(value: Float, recent: List<Float>, limit: Float = 3f): Boolean {
        if (recent.size < 3) return false
        val s = recent.sorted()
        val median = if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        return kotlin.math.abs(value - median) > limit
    }
}
