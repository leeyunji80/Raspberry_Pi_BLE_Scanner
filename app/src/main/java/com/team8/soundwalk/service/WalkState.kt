package com.team8.soundwalk.service

import com.team8.soundwalk.domain.WalkSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 서비스와 UI 가 공유하는 상태. UI(김서현)는 이 StateFlow 들을 구독하면 된다.
 * 규모가 커지면 DI/ViewModel 로 옮긴다(지금은 뼈대라 단순 싱글턴).
 */
object WalkState {
    /** 디버그 빌드 전용: adb 로 넣은 가짜 광고(수신 경로 점검용). */
    val debugAds = kotlinx.coroutines.flow.MutableSharedFlow<com.team8.soundwalk.ble.RawAdvertisement>(extraBufferCapacity = 64)

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    private val _snapshot = MutableStateFlow<WalkSnapshot?>(null)
    val snapshot: StateFlow<WalkSnapshot?> = _snapshot

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs

    private val _paused = MutableStateFlow(false)
    /** 걷기 일시정지(WK-6). 서비스는 업로드를 멈추고 BLE 를 저전력으로 바꾼다. */
    val paused: StateFlow<Boolean> = _paused
    fun setPaused(v: Boolean) { _paused.value = v }

    private val _offline = MutableStateFlow(false)
    /** 업로드가 두 번 재시도에도 실패해 연결 회복을 기다리는 중(QR-02) */
    val offline: StateFlow<Boolean> = _offline
    fun setOffline(v: Boolean) { _offline.value = v }

    private val _endRequests = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** 알림의 "걷기 끝" 버튼(AC-3). 앱이 걷기를 저장하고 끝낸다. */
    val endRequests: kotlinx.coroutines.flow.SharedFlow<Unit> = _endRequests
    fun requestEnd() { _endRequests.tryEmit(Unit) }

    private val _adCounts = MutableStateFlow(0 to 0)
    /** (받은 BLE 광고 수, 센서로 해석한 수) */
    val adCounts: StateFlow<Pair<Int, Int>> = _adCounts

    fun setAdCounts(total: Int, matched: Int) { if (_adCounts.value != total to matched) _adCounts.value = total to matched }

    private val _uploadPending = MutableStateFlow(0)
    /** 서버로 아직 보내지 못한 값의 수(설정 화면에 표시) */
    val uploadPending: StateFlow<Int> = _uploadPending

    fun setUploadPending(n: Int) { _uploadPending.value = n }

    fun setRunning(value: Boolean) { _running.value = value }

    fun setSnapshot(value: WalkSnapshot?) { _snapshot.value = value }

    fun log(message: String) {
        // adb logcat -s Soundwalk 로 현장 로그를 PC 에서도 볼 수 있게 한다.
        runCatching { android.util.Log.i("Soundwalk", message) }
        val time = SimpleDateFormat("HH:mm:ss", Locale.KOREA).format(Date())
        _logs.update { (listOf("$time $message") + it).take(MAX_LOGS) }
    }

    private const val MAX_LOGS = 100
}
