package com.team8.soundwalk.domain

/** 값이 어디서 왔는지. 병합 시 더 최신 측정 시각이 우선. */
enum class Source { BLE, SERVER }

/** 센서 한 번의 측정값. BLE 광고와 서버 응답을 같은 형태로 맞춘 것. */
data class SensorReading(
    val sensorId: String,
    val tempC: Float?,
    val humidity: Float?,
    /** 아래 3개는 중간평가 5대 센서만 제공 */
    val aqi: Int?,
    val tvocPpb: Int?,
    val eco2Ppm: Int?,
    /** 센서가 기록한 측정 시각(epoch ms). 원본 단위는 확인 필요([추정] epoch 초를 ms 로 변환). */
    val measuredAtMs: Long,
    val source: Source,
    /** BLE 로 받았을 때 폰에서 보이는 센서 주소(업로드의 mac). 서버 값이면 null */
    val mac: String? = null,
)

/** 센서 한 대의 위치/식별 정보. */
data class SensorSite(
    val id: String,
    val advertisedName: String,
    val macAddress: String,
    val description: String,
    /** 서버의 1·2·5번 API 에서 쓰는 연구실 센서 이름(예: sensor 07). BLE 이름과 다르다. */
    val labName: String = "",
)

/** 지금 이 순간의 센서 하나에 대한 앱 측 상태. 음악 쪽으로 넘기는 단위. */
data class SensorState(
    val sensorId: String,
    val reading: SensorReading?,
    /** 평활화된 RSSI(dBm). 최근 수신이 없으면 null */
    val rssi: Float?,
    /** 거리 기반 음량 0..1 */
    val level: Float,
    /** 마지막 측정이 몇 분 전인지(신선도). 모르면 null */
    val staleMinutes: Int?,
    val temperatureRejected: Boolean = false,
)

/** 사용자 상태. 걷는 속도 등은 이후 위치 센서에서 채움. */
data class UserState(
    val nearestSensorId: String?,
    val speedMps: Float? = null,
)

/** 한 시점의 앱 전체 스냅샷. UI와 음악 모듈이 같이 구독. */
data class WalkSnapshot(
    val sensors: List<SensorState>,
    val user: UserState,
    val timestampMs: Long,
)
