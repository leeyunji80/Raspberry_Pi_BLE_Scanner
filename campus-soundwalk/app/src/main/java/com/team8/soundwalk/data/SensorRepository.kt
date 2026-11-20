package com.team8.soundwalk.data

import com.team8.soundwalk.ble.AdvParser
import com.team8.soundwalk.ble.BleScanner
import com.team8.soundwalk.ble.ProximityTracker
import com.team8.soundwalk.ble.RawAdvertisement
import com.team8.soundwalk.ble.SensorRegistry
import com.team8.soundwalk.domain.WalkSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** 센서 상태를 제공하는 쪽. 지금은 BLE 만, 이후 서버 값을 병합한다. */
interface SensorRepository {
    /** 일정 주기로 현재 스냅샷을 내보낸다. collect 하는 동안만 스캔한다. */
    fun snapshots(): Flow<WalkSnapshot>
}

/**
 * BLE 광고를 받아 [ProximityTracker] 로 상태를 만든다.
 * 광고 처리와 주기 틱을 한 흐름으로 합쳐 **한 코루틴에서 순서대로** 처리하므로 별도 동기화가 필요 없다.
 *
 * TODO(서버 연동): 서버 최신값/이력을 `tracker.onReading(...)` 으로 병합.
 */
class BleSensorRepository(
    private val scanner: BleScanner,
    private val registry: SensorRegistry,
    private val tickMs: Long = 500,
    private val clock: () -> Long = System::currentTimeMillis,
    /** 현장 진단 메시지(MAC 불일치, 181A 누락, 길이 오류 등)를 받는 곳. */
    private val onDiagnostic: (String) -> Unit = {},
) : SensorRepository {

    private val parser = AdvParser(registry)

    private sealed interface Event {
        data class Ad(val raw: RawAdvertisement) : Event
        data object Tick : Event
    }

    override fun snapshots(): Flow<WalkSnapshot> {
        val tracker = ProximityTracker(registry.all.map { it.id })
        val ads = scanner.advertisements().map<RawAdvertisement, Event> { Event.Ad(it) }
        val ticks: Flow<Event> = flow {
            while (true) {
                emit(Event.Tick)
                kotlinx.coroutines.delay(tickMs)
            }
        }
        return merge(ads, ticks).map { event ->
            if (event is Event.Ad) handle(tracker, event.raw)
            tracker.snapshot(clock())
        }.filterTicksOnly(tickMs)
    }

    private fun handle(tracker: ProximityTracker, raw: RawAdvertisement) {
        when (val r = parser.parse(raw.name, raw.mac, raw.rssi, raw.serviceData, raw.receivedAtMs)) {
            is AdvParser.Result.Ok -> tracker.onAdvertisement(r.ad.sensorId, r.ad.rssi, r.ad.reading, r.ad.receivedAtMs)
            AdvParser.Result.NotOurs -> Unit
            is AdvParser.Result.MacMismatch -> onDiagnostic("${r.name} 광고를 발견했지만 MAC이 등록값과 다릅니다: 수신 ${r.mac}")
            is AdvParser.Result.MissingServiceData -> onDiagnostic("${r.sensorId}: 181A Service Data가 없습니다.")
            is AdvParser.Result.BadLength -> onDiagnostic("${r.sensorId}: Service Data 길이 오류: ${r.length}바이트 (필요 13바이트)")
        }
    }
}

/**
 * 광고가 초당 수십 건 들어와도 스냅샷은 [intervalMs] 간격으로만 내보내도록 솎아낸다.
 */
private fun Flow<WalkSnapshot>.filterTicksOnly(intervalMs: Long): Flow<WalkSnapshot> = flow {
    var last = Long.MIN_VALUE
    collect { snap ->
        if (snap.timestampMs - last >= intervalMs) {
            last = snap.timestampMs
            emit(snap)
        }
    }
}
