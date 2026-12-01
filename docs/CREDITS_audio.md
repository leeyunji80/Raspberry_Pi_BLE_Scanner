# 오디오 샘플 출처 (app/src/main/res/raw)

앱에 들어 있는 악기 원샷 샘플은 아래 공개 라이브러리에서 앞부분만 잘라 16비트 모노 32kHz 로 바꾸고 음량을 맞춘 것이다. 모두 CC0(퍼블릭 도메인)이라 표기 의무는 없지만 출처를 남긴다. 다시 만들려면 `python -I tools/fetch_samples.py --raw <임시 폴더> --out app/src/main/res/raw`.

| 파일 | 출처 | 라이선스 |
|---|---|---|
| `pno_*` 그랜드 피아노, `sax_*` 테너 색소폰, `dr_shaker`·`dr_tamb`·`dr_clap` | Versilian Community Sample Library (VCSL), Versilian Studios — https://github.com/sgossner/VCSL | CC0 1.0 |
| `str_*` 현악 섹션 | VS Chamber Orchestra 2 Community Edition, Versilian Studios — https://github.com/sgossner/VSCO-2-CE | CC0 1.0 |
| `gtr_*` 스틸 기타(Martin HD28), `ep_*` 일렉트릭 피아노(jRhodes) | Jeff Learman, Discord SFZ GM Bank — https://github.com/sfzinstruments/Discord-SFZ-GM-Bank | CC0 (악기 sfz 헤더) |
| `ep_*` 원본 | jRhodes3d — https://github.com/sfzinstruments/jlearman.jRhodes3d | CC BY 4.0 (원본 저장소 기준, 표기 권장) |
| `ubass_*` 더블베이스 | D. Smolken — https://github.com/sfzinstruments/dsmolken.double-bass | CC0 1.0 |
| `ebass_*` 일렉 베이스 | Growlybass, Karoryfer Samples — https://github.com/sfzinstruments/karoryfer.growlybass | CC0 1.0 |
| `dr_kick`·`dr_snare`·`dr_xstick`·`dr_hat`·`dr_ohat`·`dr_ride`, `dr_l*` | Virtuosity Drums, Versilian Studios & Karoryfer Samples — https://github.com/sfzinstruments/virtuosity_drums | CC0 1.0 |
| `dr_brush`·`dr_stir`·`dr_bride`·`dr_bhat` | Swirly Drums, Karoryfer Samples — https://github.com/sfzinstruments/karoryfer.swirly-drums | CC0 1.0 |
| `dr_e*` 전자 드럼 | stargate-sample-pack (fugue-state-audio) — https://github.com/stargatedaw/stargate-sample-pack | CC0 1.0 (저장소 LICENSE) |

앱 안 크레딧 문구(예: 설정 → 정보): "Electric piano samples from jRhodes3d by Jeff Learman (CC BY 4.0). Other instrument samples: VCSL, VSCO 2 CE, Virtuosity Drums, Swirly Drums, Growlybass, D. Smolken double bass, stargate-sample-pack (CC0)."
