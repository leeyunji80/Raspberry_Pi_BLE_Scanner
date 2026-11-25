package com.team8.soundwalk.data

import com.team8.soundwalk.domain.UserState
import com.team8.soundwalk.domain.WalkSnapshot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** 실제 걷기에서 스냅샷이 한 번도 나가지 않던 버그(정수 넘침)의 재발 방지. */
class SnapshotThrottleTest {
    private fun snap(t: Long) = WalkSnapshot(emptyList(), UserState(null), t)

    @Test fun `현재 시각(epoch ms) 스냅샷도 첫 번째는 바로 내보낸다`() = runBlocking {
        val now = 1_795_573_197_000L
        val out = flowOf(snap(now)).filterTicksOnly(500).toList()
        assertEquals(listOf(now), out.map { it.timestampMs })
    }

    @Test fun `간격보다 촘촘한 스냅샷은 솎아낸다`() = runBlocking {
        val t = 1_795_573_197_000L
        val out = flowOf(snap(t), snap(t + 100), snap(t + 499), snap(t + 500), snap(t + 900), snap(t + 1_000)).filterTicksOnly(500).toList()
        assertEquals(listOf(t, t + 500, t + 1_000), out.map { it.timestampMs })
    }
}
