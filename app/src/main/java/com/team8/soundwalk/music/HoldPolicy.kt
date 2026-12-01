package com.team8.soundwalk.music

/**
 * 센서를 놓친 뒤 마지막 구역 소리를 얼마나 유지할지(QR-01). 값은 초기 설계값이다.
 *
 * 2026-12-01: 예전에는 유지 시간에 끝이 없어 센서에서 멀리 떠나도 음악이 계속 났다.
 * 이제 마지막으로 들은 뒤 [HOLD_MS] 동안 [HOLD_LEVEL] 로 유지하고, [HOLD_FADE_MS] 동안 줄여 끈다.
 * 스캔이 멈춘 경우(서비스 오류·블루투스 꺼짐)는 부르는 쪽(AppViewModel.driveWalkMusic)에서 0 으로 둔다.
 */
object HoldPolicy {
    /** 센서가 끊긴 뒤 유지하는 마지막 구역 소리의 크기 */
    const val HOLD_LEVEL = 0.3f
    /** 마지막으로 센서를 들은 뒤 [HOLD_LEVEL] 을 그대로 유지하는 시간. 센서 간격(약 100m, 수신 반경 약 50m)을 걷는 동안의 빈 구간을 메운다. */
    const val HOLD_MS = 30_000L
    /** 유지 시간이 지난 뒤 소리를 0 까지 줄이는 시간 */
    const val HOLD_FADE_MS = 15_000L

    /** 마지막으로 들은 지 [sinceMs] 지났을 때의 유지 크기. 한 번도 못 들었으면(null) 0. */
    fun levelAfter(sinceMs: Long?): Float = when {
        sinceMs == null || sinceMs < 0 -> 0f
        sinceMs <= HOLD_MS -> HOLD_LEVEL
        sinceMs >= HOLD_MS + HOLD_FADE_MS -> 0f
        else -> HOLD_LEVEL * (1f - (sinceMs - HOLD_MS).toFloat() / HOLD_FADE_MS)
    }
}
