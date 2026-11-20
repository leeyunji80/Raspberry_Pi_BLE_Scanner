# BLE · 서버 연동 설계 (초안 v0.1)

작성: 이원찬 담당 영역 (Android 앱 · 통신 · 통합) / 12주차 시스템 설계
상태: **초안 v0.2**. 기존 실습 APK 분석 결과([기존_실습앱_분석.md](기존_실습앱_분석.md))를 반영함. `[가정]` 표시는 아직 확인이 필요한 항목.

> **v0.2 변경 요약**: 센서 값은 BLE 광고(Service Data 0x181A, 13바이트 LE)에 실려 오는 것이 확인됨 → GATT 불필요. 기존 서버 API는 `POST sensor/opensrc/upload/`(업로드)만 확인됨 → **조회(GET) API는 아직 없음**. 센서 5대(opensrc1~5)만 등록되어 있음.

---

## 1. 목표와 범위

| 구분 | 내용 |
|---|---|
| MVP | 근처 센서 인식(BLE) → 센서 값 확보 → 전처리 모듈 → 음악 모듈에 전달 |
| 제외(시간 남으면) | 걷기 기록 저장, 공유, 랩드 |
| 성공 기준 | 센서 근처를 걸을 때 2~3초 내 "가장 가까운 센서"와 거리별 음량이 갱신됨. 화면을 꺼도 유지됨 |

## 2. 데이터 경로: BLE와 서버를 둘 다 쓰는 이유

PPT 6페이지 도식은 BLE 광고 수집과 서버 조회가 둘 다 나온다. 역할을 이렇게 나누는 것을 제안한다.

| 필요한 값 | 출처 | 이유 |
|---|---|---|
| 센서와의 거리(음량) | **BLE RSSI** | 서버로는 알 수 없는 "지금 내 옆" 정보 |
| 가장 가까운 센서 ID | **BLE** | 구역 전환의 기준 |
| 센서 현재값(온도, 습도, CO₂ 등) | BLE 광고 `[가정]` 또는 서버 | 광고에 실려 오면 서버 없이도 동작 |
| 캠퍼스 평균과의 차이, 순위, 이웃 센서 차이 | **서버** | 전체 센서 값이 있어야 계산됨 |
| 최근 10분·1시간 변화, 일교차, 어제 대비 | **서버** | 이력이 필요함 |
| 데이터 신선도(오래된 센서) | 서버 타임스탬프 | 음악에서 "먹먹함"으로 표현 |

핵심: **BLE는 "어디에 있나", 서버는 "캠퍼스 전체 맥락"**. 한쪽이 끊겨도 동작하도록 단계적 degrade를 둔다(아래 7장).

```
[RPi 센서] --BLE 광고--> [Android 앱: BleScanner] --\
     |                                               >-- SensorRepository --> Preprocess --> MusicEngine
     +--HTTP 업로드--> [서버] --REST 조회--> [SensorApi] --/
```

## 3. 앱 모듈 구조 (제안)

```
app/
 ├ ble/        BleScanner, AdvParser, RssiFilter
 ├ network/    SensorApi(Retrofit), dto/
 ├ data/       SensorRepository (BLE + 서버 병합), Cache
 ├ domain/     SensorState, UserState, ProximityLevel
 ├ service/    WalkService (Foreground Service)
 └ music/      MusicEngine 인터페이스 (박종은 구현체 연결)
```

팀 분담 경계: `data/`까지가 이원찬, `Preprocess`는 이현지(앱 내부 모듈이므로 `domain/` 입출력 함수만 합의), `MusicEngine`은 박종은, 화면은 김서현이 `StateFlow`를 구독.

## 4. 공통 데이터 모델

```kotlin
data class SensorReading(          // 서버/BLE 어느 쪽이든 같은 형태로 정규화
    val sensorId: String,
    val tempC: Double?,
    val humidity: Double?,
    val co2: Int?,                 // 중간평가 5대만 [가정]
    val measuredAt: Long,          // epoch ms
    val source: Source             // BLE or SERVER
)

data class SensorState(            // 앱이 음악 쪽으로 넘기는 최종 단위
    val sensorId: String,
    val reading: SensorReading,
    val rssi: Int?,                // 최근 스캔에 없으면 null
    val level: Float,              // 0..1, 거리 기반 음량
    val staleMinutes: Int
)

data class UserState(val speedMps: Float, val nearestId: String?)
```

## 5. BLE 설계

### 5.1 스캔
- 연속 스캔 하나를 유지 (`SCAN_MODE_LOW_LATENCY`, 걷는 동안만). Android는 30초에 5회 스캔 시작 제한이 있으므로 **start/stop 반복 금지**.
- `ScanFilter`로 센서만 통과: **Service Data UUID `0000181a-0000-1000-8000-00805f9b34fb`** 필터(기존 앱은 필터 없이 전부 받아 콜백에서 거름 → 개선). 이름은 정규식 `^opensrc(?:_team|_week)?_?([1-5])$`, MAC은 레지스트리와 이중 확인.
- 광고 파싱(`AdvParser`, 기존 `SensorPacket.parse` 이식): Service Data **13바이트 Little-Endian** = `temp int16÷100(℃)`, `humidity uint16÷100(%)`, `AQI uint8`, `TVOC uint16(ppb)`, `eCO2 uint16(ppm)`, `timestamp uint32`(센서 시각 `[추정: epoch 초]`). 길이가 13이 아니면 폐기하고 진단 로그.
- 따라서 **센서 근처에서는 서버 없이도** 값과 거리를 모두 얻을 수 있다.

### 5.2 RSSI → 거리/음량
RSSI는 잡음이 크므로 다음 순서로 처리한다.
1. 센서별 지수이동평균(EMA, α≈0.3) 또는 칼만 필터
2. 최근 N초 안 수신 없으면 level 감쇠(페이드아웃)
3. RSSI → level 매핑(경험적): 예) -55dBm 이상 1.0, -90dBm 이하 0.0, 사이 선형
4. 가장 가까운 센서 전환에는 **히스테리시스**(새 센서가 현재보다 6dB 이상 강할 때만 전환)로 구역이 깜빡이는 것을 방지
5. level은 현장에서 걸으며 튜닝(14주차 현장 테스트 항목)

### 5.3 권한과 백그라운드
- Android 12+: `BLUETOOTH_SCAN`. 거리 기반 위치 용도이므로 `ACCESS_FINE_LOCATION`도 요청.
- `neverForLocation` 플래그는 비콘류 광고가 걸러질 수 있어 쓰지 않는 쪽을 기본으로 하고 실기기에서 검증.
- 화면을 꺼도 유지: `WalkService`(Foreground Service, Android 14는 `foregroundServiceType` 필수) + 알림 표시. 재생 중 오디오 포커스 처리.
- 센서 위치 매핑이 필요하면 서버 센서 목록의 좌표 사용.

## 6. 서버 연동 설계

### 6.1 API
**확인됨 (기존 앱 `SensorApiService`)**
- Base URL `http://203.255.81.72:10021/` (HTTP 평문, `usesCleartextTraffic=true` 필요)
- `POST sensor/opensrc/upload/` — 본문 JSON: `key, sender, sensor, rssi, temp, humidity, AQI, TVOC, eCO2, timestamp, lat, lon, mac`
- 응답: `result, status("ok"/"out_of_range"), message, detail, received_data{sensor, team}`
- `key`는 팀 API 키(소스 저장소에 올리지 않고 `BuildConfig`로 분리)

**없음 → 필요 (아래는 제안이며 서버 쪽 확인 필요) `[가정]`**
| 용도 | 요청 | 응답 |
|---|---|---|
| 센서 목록 | `GET /sensors` | id, 이름, 좌표 |
| 최신값 전체 | `GET /readings/latest` | 센서별 최신 값 |
| 이력 | `GET /readings?sensorId=&from=&to=` | 최근 1시간~24시간 |

서버에 읽기 API가 없으면 대안: ① 앱이 근처에서 본 센서만으로 계산(순위·평균이 불완전), ② 업로드된 데이터를 교수/조교가 제공하는 다른 조회 경로로 확인, ③ 팀에서 서버에 읽기 엔드포인트 추가 요청.

### 6.2 호출 정책
- 걷기 시작 시 센서 목록 1회 + 최신값 전체 폴링 **30~60초**, 이력은 시작 시 1회 + 5분 간격.
- 기술: Retrofit + OkHttp + kotlinx.serialization, 타임아웃 5초, 실패 시 지수 백오프.
- 캐시: 마지막 성공 응답을 메모리(+선택적으로 파일)에 보관해 오프라인에서도 사용.

### 6.3 병합 규칙 (`SensorRepository`)
1. 서버 최신값을 기본 값으로, BLE에서 더 최신 `measuredAt`이 오면 덮어씀
2. BLE RSSI는 값과 별개로 센서 ID 기준으로 붙임
3. 이력으로 계산할 변수(평균 차, 순위, 변화량)는 `Preprocess`에 넘기고 앱은 가공하지 않음

## 7. 장애 시 동작 (degrade)

| 상태 | 동작 |
|---|---|
| 서버 불가, BLE 정상 | 마지막 캐시값 + BLE 거리. 신선도가 떨어지므로 먹먹함 증가 |
| BLE 값 없음, 서버 정상 | 서버값 사용. 거리 정보 없으면 마지막 가까운 센서를 유지하고 level 감쇠 |
| 둘 다 불가 | 마지막 상태로 일정 시간 유지 후 페이드아웃, 안내 문구 표시 |
| 센서 보정 이슈(예: 실습에서 특정 센서가 5~6℃ 높게 읽힘) | 센서별 offset을 서버 또는 앱 설정 JSON에서 적용(이현지 전처리와 합의) |

## 8. 음악 모듈과의 계약 (박종은과 합의 필요)

```kotlin
interface MusicEngine {
    fun start(genre: String)
    fun stop()
    // 거리 변화는 자주(1~5Hz), 센서 값 변화는 천천히 들어옴
    fun updateLevels(levels: Map<String, Float>)          // 센서별 음량
    fun updateParams(params: Map<String, Float>)          // 전처리된 0..1 변수
}
```

센서 값 자체는 몇 분 단위로 변하고 음량 전환만 걷는 속도로 변하므로 두 호출 주기를 분리한다.

## 9. 테스트 전략
- **BLE**: 센서 없이도 개발되도록 `FakeBleSource`(스크립트로 RSSI 시나리오 재생)를 인터페이스로 분리. 실기기 검증은 nRF Connect로 광고 에뮬레이션 후 RPi 실센서.
- **서버**: Mock JSON(고정 응답)으로 `SensorRepository` 단위 테스트.
- **현장**: 14주차 캠퍼스 테스트용 로그(시간, 센서, RSSI, level) 저장 기능.

## 10. 주차별 작업 (이원찬)

| 주차 | 작업 |
|---|---|
| 12 | 기존 코드 분석 → 이 문서 확정, Android 프로젝트 생성, `SensorReading`/`MusicEngine` 인터페이스 합의 |
| 13 | BleScanner+RssiFilter, SensorApi+Repository, WalkService, 음악 모듈 연결 |
| 14 | 통합, RSSI 튜닝, 통신 오류 수정, 현장 로그 |
| 15 | 최종 점검, 시연 지원 |

## 11. 확인이 필요한 질문 (우선순위 순)
~~1. BLE 방식~~ → **해결**: 광고 Service Data 13바이트(0x181A), GATT 불필요.
~~3. 광고에 오는 값~~ → **해결**: 온도, 습도, AQI, TVOC, eCO₂, 센서 시각(위치는 없음, 폰 GPS를 별도 업로드).

1. 서버 **조회(GET) API**가 있는가? 없으면 위 6.1의 대안 중 무엇으로 갈지
2. 앱이 **업로드도 계속 해야 하는가**? (실습 과제 요건이면 유지, 음악 앱만이면 생략 가능)
3. 센서가 5대(opensrc1~5)뿐인가, 캠퍼스 전체로 확장하는가? 확장 시 광고 이름과 MAC 규칙
4. 센서 보정 offset(실습의 sensor 15 이슈)은 어디서 관리하나?
5. 전처리(이현지)는 앱 안에서 도나, 서버에서 하나?
6. 테스트 기기와 Android 버전 (기존 앱은 minSdk 34)
7. 기존 APK 파일명의 **"오류 로그"**: 어떤 오류인지(스캔 실패, 업로드 실패, 값 0 등)와 로그
8. 기존 앱의 **소스 프로젝트**(Android Studio) 보유 여부
