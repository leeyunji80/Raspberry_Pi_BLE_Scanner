package com.team8.soundwalk.data

import com.team8.soundwalk.ble.AdvParser
import com.team8.soundwalk.ble.BleScanner
import com.team8.soundwalk.ble.ProximityTracker
import com.team8.soundwalk.ble.RawAdvertisement
import com.team8.soundwalk.ble.SensorRegistry
import com.team8.soundwalk.domain.WalkSnapshot
import com.team8.soundwalk.preprocess.Preprocessor
import com.team8.soundwalk.preprocess.TemperatureSpikeFilter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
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
    /** (받은 광고 수, 우리 센서로 해석한 수)를 알려 준다. 수신 상태 화면에 쓴다. */
    private val onCounts: (total: Int, matched: Int) -> Unit = { _, _ -> },
    /** true 면 저전력 스캔(일시정지 중) */
    private val lowPower: kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.flowOf(false),
    /** 디버그 빌드에서 adb 로 넣는 가짜 광고. 실제 광고와 똑같이 처리한다. */
    private val injected: Flow<RawAdvertisement> = kotlinx.coroutines.flow.emptyFlow(),
) : SensorRepository {
    private var totalAds = 0
    private var matchedAds = 0
    private val unknownReported = HashSet<String>()

    private val parser = AdvParser(registry)
    private val tempFilter = TemperatureSpikeFilter()

    private sealed interface Event {
        data class Ad(val raw: RawAdvertisement) : Event
        data object Tick : Event
    }

    override fun snapshots(): Flow<WalkSnapshot> {
        val tracker = ProximityTracker(registry.all.map { it.id })
        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        val ads = lowPower.distinctUntilChanged().flatMapLatest { scanner.advertisements(it) }
            // 블루투스가 꺼져 있거나 스캔이 실패해도 멈추지 않고 점점 길게 쉬었다가 다시 시작한다(EX-01).
            .retryWhen { cause, attempt ->
                onDiagnostic("스캔을 시작하지 못했어요(${cause.message}). 다시 시도해요")
                delay(minOf(30_000L, 2_000L * (attempt + 1)))
                true
            }
            .map<RawAdvertisement, Event> { Event.Ad(it) }
        val ticks: Flow<Event> = flow {
            while (true) {
                emit(Event.Tick)
                kotlinx.coroutines.delay(tickMs)
            }
        }
        val fake: Flow<Event> = injected.map { Event.Ad(it) }
        var lastStat = 0L
        return merge(ads, ticks, fake).map { event ->
            val now = clock()
            if (now - lastStat >= 10_000) {
                lastStat = now
                onDiagnostic("스캔 상태: 받은 광고 ${totalAds}개, 센서로 해석 ${matchedAds}개")
            }
            if (event is Event.Ad) handle(tracker, event.raw)
            onCounts(totalAds, matchedAds)
            tracker.snapshot(clock())
        }.filterTicksOnly(tickMs)
    }

    private fun hex(b: ByteArray?) = b?.joinToString(" ") { "%02X".format(it) } ?: ""

    private fun handle(tracker: ProximityTracker, raw: RawAdvertisement) {
        totalAds++
        // -100~0dBm 밖의 RSSI 는 잘못 잰 값이라 거리·음량 계산과 업로드에서 뺀다(DC-4).
        if (raw.rssi !in -100..0) return
        when (val r = parser.parse(raw.name, raw.mac, raw.rssi, raw.serviceData, raw.receivedAtMs)) {
            is AdvParser.Result.Ok -> {
                matchedAds++
                val ad = r.ad
                val reading = ad.reading
                val decision = tempFilter.check(ad.sensorId, reading.measuredAtMs, ad.receivedAtMs, reading.tempC)
                if (decision == TemperatureSpikeFilter.Result.SPIKE || decision == TemperatureSpikeFilter.Result.OUT_OF_RANGE) {
                    tracker.onRejectedTemperature(ad.sensorId, ad.rssi, ad.receivedAtMs, reading.measuredAtMs)
                    if (unknownReported.add("temp-rejected/${ad.sensorId}/$decision")) {
                        onDiagnostic("온도 이상값 제외: ${ad.sensorId} ${reading.tempC}℃ ($decision)")
                    }
                    return
                }
                // CO2/eCO2 유효 범위를 벗어난 값도 음악·업로드용 측정값으로 넘기지 않는다.
                // 정상 원시값만 유지하며 보정은 화면·음악 경로에서 따로 수행한다.
                val validReading = reading.copy(eco2Ppm = reading.eco2Ppm.takeIf { Preprocessor.validEco2(it) })
                tracker.onAdvertisement(ad.sensorId, ad.rssi, validReading, ad.receivedAtMs)
                if (raw.viaFilter && unknownReported.add("filter-ok")) onDiagnostic("필터 스캔으로도 센서를 받았어요(화면을 꺼도 들려요): ${r.ad.sensorId}")
                // 센서를 처음 들었을 때 한 번 남긴다(현장에서 형식·값 확인용).
                if (unknownReported.add("ok/${r.ad.sensorId}")) {
                    onDiagnostic("수신: ${r.ad.sensorId} ${r.ad.rssi}dBm 기온 ${r.ad.reading.tempC} CO2 ${r.ad.reading.eco2Ppm} [${hex(raw.serviceData)}]")
                }
            }
            AdvParser.Result.NotOurs -> {
                // 센서일 수 있는 0x181A 광고인데 이름을 모를 때, 현장에서 형식 차이를 찾을 수 있게 이름·바이트를 한 번만 남긴다.
                val len = raw.serviceData?.size
                if (len != null && unknownReported.add("${raw.name}/$len")) {
                    onDiagnostic("알 수 없는 0x181A 광고: 이름 '${raw.name ?: "(없음)"}', ${len}바이트 [${hex(raw.serviceData)}], ${raw.mac}")
                } else if (len == null && raw.name?.contains("opensrc", ignoreCase = true) == true && unknownReported.add("${raw.name}/none")) {
                    // opensrc 이름인데 0x181A 가 없으면 다른 UUID 로 보낸 것일 수 있다.
                    onDiagnostic("opensrc 광고인데 0x181A 가 없어요: '${raw.name}' ${raw.mac}, 다른 Service Data: ${raw.allServiceData.entries.joinToString { it.key + "=" + hex(it.value) }.ifEmpty { "없음" }}")
                }
            }
            is AdvParser.Result.MacMismatch -> onDiagnostic("${r.name} 광고를 발견했지만 MAC이 등록값과 다릅니다: 수신 ${r.mac}")
            is AdvParser.Result.MissingServiceData -> onDiagnostic("${r.sensorId}: 181A Service Data가 없습니다.")
            is AdvParser.Result.BadLength -> if (unknownReported.add("${r.sensorId}/len${r.length}"))
                onDiagnostic("${r.sensorId}: Service Data 길이 오류: ${r.length}바이트 [${hex(raw.serviceData)}] (opensrc 13바이트 이상, 연구실 센서 4 또는 8바이트 이상)")
            is AdvParser.Result.Implausible -> if (unknownReported.add("${r.sensorId}/implausible"))
                onDiagnostic("${r.sensorId}: 값이 이상해요. 원본 [${hex(r.bytes)}] ${raw.mac}")
        }
    }
}

/**
 * 광고가 초당 수십 건 들어와도 스냅샷은 [intervalMs] 간격으로만 내보내도록 솎아낸다. 첫 스냅샷은 항상 내보낸다.
 *
 * 2026-11-25 수정: 예전에는 초깃값을 Long.MIN_VALUE 로 두고 `시각 - last` 를 계산해 정수가 넘쳐(음수) 한 번도 내보내지 못했다.
 * 그래서 실제 걷기에서는 센서를 받아도 화면·음악·업로드에 아무것도 전달되지 않았다.
 */
internal fun Flow<WalkSnapshot>.filterTicksOnly(intervalMs: Long): Flow<WalkSnapshot> = flow {
    var last: Long? = null
    collect { snap ->
        val prev = last
        if (prev == null || snap.timestampMs - prev >= intervalMs) {
            last = snap.timestampMs
            emit(snap)
        }
    }
}
