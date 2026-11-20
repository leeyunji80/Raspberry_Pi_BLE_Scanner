package com.team8.soundwalk.music

import com.team8.soundwalk.domain.WalkSnapshot

/**
 * 음악 모듈과 앱 사이의 계약(박종은 담당 구현체가 이 인터페이스를 구현).
 *
 * 호출 주기가 다르다:
 *  - [updateLevels] : 걷는 속도에 맞춰 자주(1~5Hz). 센서별 음량 0..1
 *  - [updateParams] : 센서 값 기반 파라미터. 느리게(수 초~분). 전처리(이현지) 출력, 이름 → 0..1
 */
interface MusicEngine {
    fun start(genre: String)
    fun stop()
    fun updateLevels(levels: Map<String, Float>)
    fun updateParams(params: Map<String, Float>)
}

/** 구현체 연결 전까지 쓰는 가짜 엔진. 호출 내용을 [log] 로 남긴다. */
class LogMusicEngine(private val log: (String) -> Unit = {}) : MusicEngine {
    override fun start(genre: String) = log("music.start($genre)")
    override fun stop() = log("music.stop()")
    override fun updateLevels(levels: Map<String, Float>) =
        log("levels " + levels.entries.joinToString { "${it.key}=${"%.2f".format(it.value)}" })

    override fun updateParams(params: Map<String, Float>) =
        log("params " + params.entries.joinToString { "${it.key}=${"%.2f".format(it.value)}" })
}

/** 스냅샷에서 센서별 음량 맵을 만든다. */
fun WalkSnapshot.toLevels(): Map<String, Float> = sensors.associate { it.sensorId to it.level }
