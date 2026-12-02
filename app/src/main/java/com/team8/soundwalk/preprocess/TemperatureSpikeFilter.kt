package com.team8.soundwalk.preprocess

/**
 * DP-1: 센서별 최근 5개의 정상 측정값을 보관한다.
 * 3개 이상일 때 중앙값에서 3℃ 초과 차이가 나면 제외한다.
 * 같은 측정 시각의 반복 광고는 중복 표본으로 세지 않는다.
 * 마지막 정상 수신 후 10분을 넘으면 오래된 기준을 비워 실제 환경 변화에 적응한다.
 */
class TemperatureSpikeFilter(
    private val window: Int = 5,
    private val resetAfterMs: Long = 600_000L,
) {
    enum class Result { ACCEPT, MISSING, OUT_OF_RANGE, SPIKE }
    private class State {
        val recent = ArrayDeque<Float>()
        var lastSampleAt: Long? = null
        var lastResult = Result.MISSING
        var lastAcceptedAt: Long? = null
    }

    private val states = HashMap<String, State>()

    fun check(id: String, measuredAtMs: Long, receivedAtMs: Long, temp: Float?): Result {
        if (temp == null) return Result.MISSING
        if (!Preprocessor.validTemp(temp)) return Result.OUT_OF_RANGE
        val state = states.getOrPut(id) { State() }
        if (state.lastSampleAt == measuredAtMs) return state.lastResult
        if (state.lastAcceptedAt?.let { receivedAtMs - it > resetAfterMs } == true) {
            state.recent.clear()
        }
        val result = when {
            Preprocessor.isSpike(temp, state.recent.toList()) -> Result.SPIKE
            else -> {
                state.recent.addLast(temp)
                while (state.recent.size > window) state.recent.removeFirst()
                state.lastAcceptedAt = receivedAtMs
                Result.ACCEPT
            }
        }
        state.lastSampleAt = measuredAtMs
        state.lastResult = result
        return result
    }
}
