# 캠퍼스 사운드워크 (8팀) — 작업 안내

캠퍼스 가로등 센서(BLE)와 공용 서버 값을 걸으면서 음악으로 바꾸는 Android 앱. 담당: 이원찬(앱·BLE/HTTP·통합).
현재 상태와 다음 할 일은 **`docs/작업현황.md`** 를 먼저 읽는다.

## 꼭 지킬 규칙
- **서버 이력(history) 조회는 어제·오늘의 짧은 구간만.** ① 오늘 0시~지금 ② 어제 같은 시각 ±15분. 7일 등 긴 범위 금지(서버 마비 우려, 팀 원칙). `data/HistoryRepository.kt` 의 `targets()`, `MAX_PAGES` 를 넓히지 말 것.
- **서버 업로드(`/sensor/sensing/`)는 인증 없이 운영 데이터에 즉시 반영된다.** 기본 꺼짐 유지. 테스트 목적으로 켜지 말 것.
- **팀 API 키는 `local.properties`(git 제외)에만 둔다.** 소스·문서·커밋·이 파일에 키 값을 쓰지 않는다.
- **폰(adb) 조작 전 전면 앱 확인.** `dumpsys activity activities | grep topResumedActivity` 가 `com.team8.soundwalk` 일 때만 탭·캡처. 아니면 멈추고 알린다. 걷기가 진행 중이면(logcat "걷기 상태") 설치로 끊기 전에 사용자에게 묻는다.
- 화면 좌표: 스크린샷은 1189×2576 으로 보이고 실제는 1440×3120 → 좌표 ×1.21.

## 빌드·확인
```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest -q
"$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" install -r app/build/outputs/apk/debug/app-debug.apk
"$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" logcat -d -s Soundwalk
```
- 디버그 빌드는 5초마다 `걷기 상태: … 들림 s1 0.71 …` 을 logcat 에 남긴다. 센서를 처음 받으면 `수신: 이름 RSSI 값 [원본 바이트]`.
- 센서 없이 수신→화면→음악 경로 점검(디버그 빌드, 실제 걷기 중): 브로드캐스트 `com.team8.soundwalk.DEBUG_AD` 에 `name`, `mac`, `rssi`, `hex`(공백 구분 바이트) 를 넣는다. 예시는 `service/WalkService.kt` 의 `registerDebugReceiver` 주석.
- 스캔 필터 동작 확인: `adb shell dumpsys bluetooth_manager | grep team8` (필터별 Results 수).

## 구조 요약
- `ble/` 스캔(필터+무필터 동시)·패킷 해석(opensrc 13바이트 이상, 연구실 센서 4/8바이트)·근접도
- `data/` 서버 지도→센서(`CampusMapper`), 이력 캐시, 업로드 큐, `SensorRepository`(스냅샷)
- `music/` `MusicEngine` 인터페이스 + 음악 엔진 v2(`SynthCore`: 장르 작곡 규칙, `Harmony`, 샘플 `SampleBank`+`res/raw`, `Reverb`, `HoldPolicy`). 설계·근거는 `docs/음악엔진_설계.md`, 샘플 출처는 `docs/CREDITS_audio.md`(CC0 만, 새 샘플도 라이선스 확인 후 `tools/fetch_samples.py` 로)
- `ui/` Compose 화면, `AppViewModel`(걷기·재생·음악 구동)
- 설계 문서: `docs/설계문서/` (11/23 제출본 이후 계속 수정 중)
