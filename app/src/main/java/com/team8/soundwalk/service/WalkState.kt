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
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    private val _snapshot = MutableStateFlow<WalkSnapshot?>(null)
    val snapshot: StateFlow<WalkSnapshot?> = _snapshot

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs

    private val _uploadPending = MutableStateFlow(0)
    /** 서버로 아직 보내지 못한 값의 수(설정 화면에 표시) */
    val uploadPending: StateFlow<Int> = _uploadPending

    fun setUploadPending(n: Int) { _uploadPending.value = n }

    fun setRunning(value: Boolean) { _running.value = value }

    fun setSnapshot(value: WalkSnapshot?) { _snapshot.value = value }

    fun log(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.KOREA).format(Date())
        _logs.update { (listOf("$time $message") + it).take(MAX_LOGS) }
    }

    private const val MAX_LOGS = 100
}
