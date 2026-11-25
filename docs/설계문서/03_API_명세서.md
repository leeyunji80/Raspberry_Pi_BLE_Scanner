# 03. API 명세서

핵심 기능에 관련된 API만 적는다. 서버는 수업 공용 서버(`센서_공용_API_v4`)이며 우리가 만들지 않는다. 앱이 **호출하는** 인터페이스와, 앱이 **BLE로 받는** 패킷 형식을 적었다.

- 서버 주소: `http://203.255.81.72:10021`
- 응답 형식: JSON, 인코딩 UTF-8
- 센서 이름: 서버에서는 연구실 이름(`sensor 01`~`sensor 34`). opensrc 센서는 BLE에서만 `opensrc1~5`로 보이고, 서버에는 **연구실 이름**으로 보낸다(대응표는 01 문서 부록 B).

| ID | 기능 | Method | URL | 호출 시점 | 관련 요구사항 |
|---|---|---|---|---|---|
| API-1 | 센서 최신 값 조회 | GET | `/sensor/api/map` | 시작 시, 60초마다 | FR-SRV-01~04 |
| API-2 | 센서 값 업로드 | GET | `/sensor/sensing/` | 센서당 60초에 1건 이하 | FR-UP-01~07 |
| API-3 | 센서 과거 값 조회 | GET | `/sensor/api/history` | 필요할 때(분당 25회 이하) | FR-SRV-05~06 |
| BLE-1 | 센서 BLE 광고 수신 | (BLE) | Service UUID 0x181A | 약 2초마다 | FR-BLE-01~08 |

---

## API-1. 센서 최신 값 조회

| 항목 | 내용 |
|---|---|
| Method / URL | `GET http://203.255.81.72:10021/sensor/api/map` |
| 인증 | 없음 |
| Request | 파라미터 없음 |
| 용도 | 지도에 센서 위치와 현재 온도·CO₂를 그린다. 순위·평균과의 차이·가장 따뜻한/추운 곳 계산의 입력이다. |

**Response 200** (JSON 배열)
```json
[
  {
    "sensor": "sensor 18",
    "latitude": 36.62752,
    "longitude": 127.453162,
    "temperature": 8,
    "co2": 1112,
    "time": "Tue Nov 10 07:09:55 2026",
    "fresh": false,
    "mode": "direct"
  }
]
```

| 필드 | 형식 | 설명 | 앱에서의 처리 |
|---|---|---|---|
| sensor | String | 센서 이름(`sensor 01` 형식) | 내부 id |
| latitude, longitude | double | 센서 설치 위치 | 지도 좌표 |
| temperature | integer | 기온, **소수점 버림** | 온도·순위 계산. 소수점은 없다 |
| co2 | integer | CO₂ ppm | 습도가 없는 센서의 대체 변수 |
| time | String | 측정 시각(KST) | 같은 센서 중복 시 최신 선택, "N시간 전" 표시 |
| fresh | Boolean | 1시간 이내 갱신이면 true | false면 흐리게·먹먹하게 |
| mode | String | `direct` 또는 `mobile` | 같은 센서가 두 번 나오면 time이 최신인 항목 사용 |

**앱의 주의사항**
- 배열 크기는 센서 수(34)+3이다. 위치가 없거나 데이터가 없는 센서는 응답에서 빠진다(예: 36개). 빠진 센서는 지도에 그리지 않는다.
- `pws01`, `vs01`, `vs02`는 미사용 센서이므로 무시한다.
- opensrc 센서 5대는 `sensor 07, 15, 31, 32, 33`으로 나온다.

**오류 처리**: 네트워크 실패·5xx → 마지막으로 받은 값을 유지하고 재시도(60초, 이후 최대 5분 간격). 200이지만 JSON이 아니면 폐기.

---

## API-2. 센서 값 업로드

| 항목 | 내용 |
|---|---|
| Method / URL | `GET http://203.255.81.72:10021/sensor/sensing/` |
| 인증 | **없음** (운영 데이터와 실시간 지도에 즉시 반영됨 → 테스트 주의) |
| 용도 | 폰이 BLE로 받은 opensrc 센서 값을 서버로 보낸다(mode=mobile). |

**Request (쿼리 파라미터)**

| 파라미터 | 형식 | 필수 | 설명 | 앱이 채우는 값 |
|---|---|---|---|---|
| mac | String | 필수 | 센서 MAC | 광고에서 본 MAC (예: `88:A2:9E:9B:5F:09`) |
| sensor | String | 필수 | 센서 이름 | **연구실 이름** (opensrc1 → `sensor 07`) |
| sender | String | 필수 | 전송 기기 ID | 앱 설치 때 만든 UUID |
| mode | String | 필수 | `direct` 또는 `mobile` | 항상 `mobile` |
| temp | float | 필수 | 온도 ℃ | 패킷 온도(×100 값을 100으로 나눔) |
| co2 | integer | 필수 | CO₂ ppm | opensrc는 **eCO₂** |
| time | float | 필수 | 측정 시각(unix timestamp) | 패킷 timestamp(이상하면 수신 시각) |
| rssi | integer | 선택 | 수신 신호 세기 dBm | 평활한 RSSI(반올림) |

- **보내지 않는 값**: 습도, AQI, TVOC(받는 칸이 없음), 폰 GPS 위치.
- 주소는 `/sensor/sensing/`처럼 **마지막에 `/`**를 붙이고, **마지막 값 뒤에는 `/`를 붙이지 않는다**(rssi에 포함되어 저장 실패).
- 값에 공백이 있으면(`sensor 07`) URL 인코딩한다(`sensor%2007`).

**예시**
```
GET /sensor/sensing/?mac=88:A2:9E:9B:5F:09&sensor=sensor%2007&sender=3f2c9e0a-5b8a-4c1e-9a77-1e2d3c4b5a69&mode=mobile&temp=14.37&co2=612&time=1795700000&rssi=-71
```

**Response**

| 상태 | Body | 의미 | 앱 동작 |
|---|---|---|---|
| 200 | `{"status":"success","message":"Data received","id":123}` | 저장됨 | 큐에서 제거 |
| 400 | `{"error":"Invalid parameters"}` | temp·co2·time 누락 | 재시도 없이 폐기, 로그 |
| 400 | `{"error":"Missing required parameters", "missing":[…]}` | mac·sensor·sender 누락 | 재시도 없이 폐기, 로그 |
| 400 | `{"error":"Invalid data types"}` | temp·co2·time이 숫자 아님 | 재시도 없이 폐기, 로그 |
| 400 | `{"error":"Empty required parameters"}` | 필수 문자열이 빈 값 | 재시도 없이 폐기, 로그 |
| 400 | `{"error":"Server error"}` | 그 밖의 저장 실패(예: rssi가 숫자가 아님) | 재시도 없이 폐기, 로그 |
| 5xx / 타임아웃 | - | 서버·네트워크 문제 | 큐 보관, 지수 백오프 재시도(최대 5분) |

---

## API-3. 센서 과거 값 조회

| 항목 | 내용 |
|---|---|
| Method / URL | `GET http://203.255.81.72:10021/sensor/api/history` |
| 인증 | 헤더 `X-API-Key: opensrc-team <팀 번호>` (팀 key, 빌드 설정에서 주입, 저장소에 올리지 않음) |
| 용도 | "최근 1시간 변화", "오늘 일교차", "어제 대비", 센서별 오프셋 계산 |

**Request (쿼리 파라미터)**

| 파라미터 | 형식 | 필수 | 설명 |
|---|---|---|---|
| sensor | String | 필수 | 센서 **1개**(예: `sensor 33`) |
| start | String/float | 필수 | 시작(`2026-11-01`, `2026-11-01T13:00` KST 또는 unix timestamp) |
| end | 같음 | 선택 | 끝(해당 시각 미포함). 생략하면 start+7일과 현재 중 이른 쪽 |
| mode | String | 선택 | `direct` 또는 `mobile`. 생략하면 둘 다 |
| limit | integer | 선택 | 기본 1000, 최대 5000 |
| cursor | String | 선택 | 직전 응답의 `next_cursor` |

**Response 200**
```json
{
  "sensor": "sensor 33", "mode": null,
  "start": 1794668400.0, "end": 1794739031.6, "count": 1000,
  "rows": [
    { "time": "2026-11-15T00:00:07+09:00", "timestamp": 1794668407.03,
      "sensor": "sensor 33", "mode": "direct",
      "temp": 19.598, "co2": 620, "rssi": null,
      "mac": "D8:3A:DD:C1:89:5B", "sender": "sensor" }
  ],
  "next_cursor": "MTc5…", "next": "/sensor/api/history?cursor=MTc5…&sensor=sensor+33&start=2026-11-15"
}
```
- `rows`는 측정 시각이 오래된 순이다. `next_cursor`가 null이면 마지막 페이지다. `temp`는 소수점이 있다.

**오류**

| 상태 | 의미 | 앱 동작 |
|---|---|---|
| 401 | API 키가 없거나 틀림 | 이력 기능 끔 + 설정 화면에 안내 |
| 400 | 센서 2개 이상, 기간 7일 초과, 미등록 센서 등 | 요청 코드 오류 → 로그(재시도 안 함) |
| 429, 503 | 호출 횟수 초과, 서버가 처리 중 | 헤더 `Retry-After` 초 대기 후 재시도 |

**앱의 조회 범위(서버 부하 방지)**: 어제·오늘의 짧은 구간만 조회한다. ① 오늘 0시 ~ 지금(오늘 그래프·일교차·최근 1시간 변화) ② 어제 같은 시각 앞뒤 15분(홈의 어제 비교). 요청 사이 3초 이상 띄우고, 다음 페이지는 최대 3페이지까지만 받는다. 받은 구간은 캐시하고 빠진 구간만 다시 받는다. 429/503이면 `Retry-After` 초만큼 기다렸다가 같은 요청을 최대 3번 다시 보낸다.

**사용 제한과 앱의 대응**: 요청당 센서 1대·7일·5,000행, 키당 분당 30회. 앱은 분당 20회 이하로 제한하고, 받은 기간은 캐시한다(과거 데이터는 바뀌지 않음). 7일 범위는 쓰지 않는다.

---

## BLE-1. 센서 BLE 광고 패킷 (앱이 수신)

| 항목 | 내용 |
|---|---|
| 광고 | Local name `opensrc1`~`opensrc5`, Service UUID **0x181A**(Environmental Sensing) |
| 수신 주기 | 폰 기준 약 2초에 1번 |
| Service Data | **13바이트 이상**, Little-Endian. **앞 13바이트만** 읽는다(뒤에 HMAC 검증 8바이트가 붙어 21바이트일 수 있음) |

| 바이트 | 필드 | 형식 | 변환 |
|---|---|---|---|
| 0–1 | 온도 | int16 | ÷ 100 → ℃ |
| 2–3 | 습도 | uint16 | ÷ 100 → % |
| 4 | AQI | uint8 | 1~5 |
| 5–6 | TVOC | uint16 | ppb |
| 7–8 | eCO₂ | uint16 | ppm |
| 9–12 | timestamp | uint32 | unix 초 |
| 13–20 | (있을 수 있음) HMAC 태그 | 8바이트 | 읽지 않음 |

**검증**: 이름 정규식 `^opensrc(?:_team|_week)?_?([1-5])$`와 MAC이 대응표와 일치해야 한다. 13바이트 미만이면 폐기. 온도 0이고 습도 0이면 두 값은 "없음"(opensrc3·4의 센서 문제).

**연구실 센서(`sensor N`) 광고**: Local name `sensor 1`~`sensor 34`(opensrc 5대의 연구실 번호 7·15·31·32·33은 BLE에서 opensrcN 이름만 쓰므로 제외), Service Data 8바이트, Little-Endian, **CO₂(uint16) → 기온×100(int16) → timestamp(uint32)** 순서(CO₂가 먼저). 습도·AQI·TVOC는 없다. 이름과 길이가 맞지 않으면 버린다. 이 센서들도 앱이 근접도(RSSI)로 거리를 계산해 소리를 내고, 업로드할 때는 광고 이름을 그대로 `sensor`에, 폰에서 보이는 주소를 `mac`에 보낸다.

---

## 앱 ↔ 서버 해석 일치 체크리스트 (앱·서버 담당 해석 일치)
- [x] `sensor`는 업로드 때 연구실 이름, BLE에서는 opensrc 이름
- [x] `co2` 자리에는 opensrc의 eCO₂
- [x] `time`은 unix timestamp(숫자), `temp`는 소수 가능
- [x] map의 `temperature`는 정수(소수점 버림)
- [x] 업로드는 GET이며 인증 없음, 운영 데이터에 즉시 반영
- [ ] (서버 담당 확인 필요) `time`의 단위가 초(10자리)인지 — 4번 API 예시 값(1793523347)은 초 단위이므로 초로 가정
- [ ] (서버 담당 확인 필요) 같은 `(sensor, time)` 중복 업로드의 처리 방식
