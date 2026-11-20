# 캠퍼스 사운드워크 (Android)

BLE 센서(Raspberry Pi 가로등 센서)의 환경 데이터를 음악으로 바꾸는 앱. 오픈소스개발프로젝트 8팀.

## 빌드·테스트
```bash
cp local.properties.example local.properties   # sdk.dir, team.api.key 채우기 (git 에 올리지 않음)
./gradlew :app:testDebugUnitTest               # 단위 테스트 (JVM, 기기 불필요)
./gradlew :app:assembleDebug                   # app/build/outputs/apk/debug/app-debug.apk
```
JDK 17, Android SDK 36 필요. minSdk 31, 실기기(BLE 필요)에서 동작 확인.

## 구조 (`app/src/main/java/com/team8/soundwalk`)
| 패키지 | 내용 | 담당 |
|---|---|---|
| `ble/` | `SensorPacket`(13바이트 파싱), `SensorRegistry`, `AdvParser`, `RssiFilter`, `ProximityTracker`(음량·가까운 센서), `BleScanner` | 이원찬 |
| `data/` | `SensorRepository` — 광고 → 스냅샷 Flow (서버 병합 TODO) | 이원찬 |
| `network/` | 기존 서버 업로드 API (`POST sensor/opensrc/upload/`) | 이원찬 |
| `service/` | `WalkService`(Foreground), `WalkState`(UI가 구독하는 상태) | 이원찬 |
| `music/` | `MusicEngine` 인터페이스 + `LogMusicEngine`(임시) | 박종은이 구현 |
| `domain/` | 공용 모델(`SensorReading`, `SensorState`, `WalkSnapshot`) | 공용 |
| `ui/` | 개발용 임시 화면 | 김서현이 교체 |

데이터 흐름: `BleScanner → BleSensorRepository(ProximityTracker) → WalkState / MusicEngine`

## 연동 포인트
- **음악(박종은)**: `MusicEngine` 을 구현해 `WalkService.startWalk()` 의 `LogMusicEngine` 자리에 넣기.
- **전처리(이현지)**: `WalkSnapshot` 을 입력으로 받아 `Map<String, Float>`(0..1)을 만들고 `updateParams` 로 전달.
- **UI(김서현)**: `WalkState.snapshot / running / logs` (StateFlow) 구독.

## 설계·분석 문서
- [docs/BLE_서버_연동_설계.md](docs/BLE_서버_연동_설계.md)
- [docs/기존_실습앱_분석.md](docs/기존_실습앱_분석.md)

## 아직 미확정
서버 조회(GET) API, 센서 timestamp 단위, 5대 이후 센서 확장, RSSI→음량 임계값(현장 튜닝).
