package com.team8.soundwalk.preprocess

import java.util.Locale

/**
 * DP-2: 2026-11-24~30 청주 ASOS 131 시간 관측과 센서 direct 이력 비교.
 * 야간 00~06시, 정각 ±5분 평균, 최소 12쌍/3일/표준편차 3℃ 이하.
 * 센서별 초기 추정 편차이며 절대적인 교정값이 아니다. 미검증 센서는 0.
 */
object SensorCalibration {
    private val offsets = mapOf(
        "sensor 01" to 7.6f,
        "sensor 04" to 5.3f,
        "sensor 06" to 7.0f,
        "sensor 07" to 4.7f,
        "sensor 08" to 6.2f,
        "sensor 10" to 7.9f,
        "sensor 15" to 4.0f,
        "sensor 20" to 8.3f,
        "sensor 21" to 8.1f,
        "sensor 26" to 5.3f,
        "sensor 33" to 6.6f,
    )
    private val openSrcLab = listOf(7, 15, 31, 32, 33)
    private val lab = Regex("^sensor[ _-]*0*(\\d{1,2})$")
    private val mapId = Regex("^x0*(\\d{1,2})$")
    private val openId = Regex("^(?:opensrc|s)([1-5])$")

    fun canonicalId(id: String): String? {
        val text = id.trim().lowercase(Locale.ROOT)
        val n = openId.matchEntire(text)?.groupValues?.get(1)?.toInt()?.let { openSrcLab[it - 1] }
            ?: lab.matchEntire(text)?.groupValues?.get(1)?.toInt()
            ?: mapId.matchEntire(text)?.groupValues?.get(1)?.toInt()
            ?: return null
        return if (n in 1..34) "sensor %02d".format(Locale.ROOT, n) else null
    }

    /**
     * 보정표에 없는 센서(미확정 23대)에 쓰는 공통 추정 편차 = 검증된 11대 편차의 중앙값(6.6℃).
     * 0℃(원시값 그대로)로 두면 보정된 센서(−4~−8℃)와 원시값 센서가 순위·평균에 섞여, 보정값이 없는 센서가
     * 늘 약 6℃ 더 따뜻한 곳으로 나온다(2026-12-01 병합 때 수정). 7주차 자료의 공통 편향(약 +7℃)과도 맞는다.
     */
    val DEFAULT_OFFSET: Float = offsets.values.sorted().let { v -> if (v.size % 2 == 1) v[v.size / 2] else (v[v.size / 2 - 1] + v[v.size / 2]) / 2 }

    fun offset(id: String): Float = canonicalId(id)?.let { offsets[it] } ?: DEFAULT_OFFSET
    fun hasVerifiedOffset(id: String): Boolean = canonicalId(id)?.let { it in offsets } ?: false
    fun corrected(id: String, raw: Float): Float = raw - offset(id)
}
