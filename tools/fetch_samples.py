#!/usr/bin/env python3
"""
CC0 악기 원샷 샘플을 내려받아 앱용 WAV(16비트 모노 32kHz)로 바꾼다.

    python -I tools/fetch_samples.py --raw <내려받을 임시 폴더> --out app/src/main/res/raw

- 출처와 라이선스는 docs/음악엔진_설계.md 5절과 docs/CREDITS_audio.md 에 있다. 모두 CC0 다.
- 원본은 30초 안팎으로 길어서 HTTP Range 로 앞부분만 받는다(필요한 길이 + 여유).
- 커밋 SHA 로 고정한 URL 을 써서 언제 받아도 같은 파일이 된다.
- 필요한 것: ffmpeg(PATH). 파이썬 표준 라이브러리만 쓴다.
"""
import argparse
import array
import os
import subprocess
import sys
import urllib.parse
import urllib.request
import wave

VCSL = "https://raw.githubusercontent.com/sgossner/VCSL/c1ea7bcc3c7309650ab0da9d15c9cd1fbc4a4c7e/"
VSCO = "https://raw.githubusercontent.com/sgossner/VSCO-2-CE/440300901dfe9275fd84e0b7763af1f8443ae62e/"
GM = "https://raw.githubusercontent.com/sfzinstruments/Discord-SFZ-GM-Bank/7a9c478fe331f94f246d33332f0adedb25bbbe27/Discord%20GM/Melodic/"
DBASS = "https://raw.githubusercontent.com/sfzinstruments/dsmolken.double-bass/c2985eb647109d2a8f30a70071e3e163339d7396/pizz/"
GROWLY = "https://raw.githubusercontent.com/sfzinstruments/karoryfer.growlybass/4f483268fc66b5a6d5781d421c0d11b8d08d3fc6/sustain/"
VIRT = "https://raw.githubusercontent.com/sfzinstruments/virtuosity_drums/9f04cf9a734527edfbb0a4eee1f674e45bbf71bc/Samples/"
SWIRLY = "https://raw.githubusercontent.com/sfzinstruments/karoryfer.swirly-drums/c40dafe0011cb2e54c0c220ff0fa308a11fc60f5/Samples/"
STAR = "https://raw.githubusercontent.com/stargatedaw/stargate-sample-pack/dbfd6ec52d4ed53b60bdbea5fc6adf295127c027/stargate-sample-pack/"

PNO = VCSL + "Chordophones/Zithers/Grand%20Piano%2C%20Steinway%20B/Sus/JHPiano_Sus_Close_{}_vl3_rr1.wav"
SAX = VCSL + "Aerophones/Reed%20Aerophones/Tenor%20Saxophone/Non-Vibrato/BrettTenor_NV_Main_{}_vl3_rr1.wav"

# (출력 이름, URL, 길이(초), 페이드아웃(초))
# 음높이가 있는 악기의 이름 끝 숫자는 실제로 소리 나는 MIDI 번호다(파일 이름 표기가 아니라 측정값 기준).
SAMPLES = [
    # 그랜드 피아노 (VCSL Steinway B, 이름 = 과학적 표기)
    ("pno_36", PNO.format("C2"), 2.2, 0.6), ("pno_48", PNO.format("C3"), 2.2, 0.6),
    ("pno_54", PNO.format("F%233"), 2.2, 0.6), ("pno_60", PNO.format("C4"), 2.2, 0.6),
    ("pno_66", PNO.format("F%234"), 2.2, 0.6), ("pno_72", PNO.format("C5"), 2.0, 0.6),
    # 로즈 (Discord GM jRhodes, 이름에 MIDI 번호)
    ("ep_45", GM + "005-Electric%20Piano%201/A_045__A2_3.wav", 2.0, 0.5),
    ("ep_55", GM + "005-Electric%20Piano%201/A_055__G3_3.wav", 2.0, 0.5),
    ("ep_62", GM + "005-Electric%20Piano%201/A_062__D4_3.wav", 2.0, 0.5),
    ("ep_71", GM + "005-Electric%20Piano%201/A_071__B4_4.wav", 2.0, 0.5),
    # 스틸 기타 (Discord GM Martin HD28, 약 -14 cent 는 엔진에서 보정)
    ("gtr_40", GM + "026-Acoustic%20Guitar%20(steel)/MartinGM2_040__E2_1.wav", 1.6, 0.4),
    ("gtr_46", GM + "026-Acoustic%20Guitar%20(steel)/MartinGM2_046_Bb2_1.wav", 1.6, 0.4),
    ("gtr_52", GM + "026-Acoustic%20Guitar%20(steel)/MartinGM2_052__E3_1.wav", 1.6, 0.4),
    ("gtr_58", GM + "026-Acoustic%20Guitar%20(steel)/MartinGM2_058_Bb3_1.wav", 1.6, 0.4),
    ("gtr_64", GM + "026-Acoustic%20Guitar%20(steel)/MartinGM2_064__E4_1.wav", 1.5, 0.4),
    ("gtr_71", GM + "026-Acoustic%20Guitar%20(steel)/MartinGM2_071__B4_1.wav", 1.2, 0.3),
    # 업라이트 베이스 (D. Smolken pizz forte)
    ("ubass_31", DBASS + "pizz_g1_fa.wav", 1.5, 0.4), ("ubass_38", DBASS + "pizz_d2_fa.wav", 1.5, 0.4),
    ("ubass_45", DBASS + "pizz_a2_fa.wav", 1.5, 0.4), ("ubass_52", DBASS + "pizz_e3_fa.wav", 1.4, 0.4),
    # 일렉 베이스 (Growlybass, 이름이 한 옥타브 높음)
    ("ebass_28", GROWLY + "e2_f_rr1.wav", 1.5, 0.4), ("ebass_33", GROWLY + "a2_f_rr1.wav", 1.5, 0.4),
    ("ebass_45", GROWLY + "a3_f_rr1.wav", 1.4, 0.4),
    # 테너 색소폰 (VCSL Non-Vibrato, 이름+12)
    ("sax_54", SAX.format("F%232"), 2.0, 0.5), ("sax_60", SAX.format("C3"), 2.0, 0.5),
    ("sax_66", SAX.format("F%233"), 2.0, 0.5), ("sax_72", SAX.format("C4"), 2.0, 0.5),
    # 현악 패드 (VSCO 2 CE 섹션 비브라토, 이름+12). 활 어택이 천천히 부푸는 것이 자연스러워 앞을 자르지 않는다.
    ("str_43", VSCO + "Strings/Cello%20Section/susvib/susvib_G1_v3_1.wav", 4.0, 1.0),
    ("str_50", VSCO + "Strings/Cello%20Section/susvib/susvib_D2_v3_1.wav", 4.0, 1.0),
    ("str_62", VSCO + "Strings/Violin%20Section/susVib/VlnEns_susVib_D3_v2.wav", 4.0, 1.0),
    ("str_69", VSCO + "Strings/Violin%20Section/susVib/VlnEns_susVib_A3_v2.wav", 4.0, 1.0),
    # 어쿠스틱 드럼 (Virtuosity Drums)
    ("dr_kick", VIRT + "kickmic/kick/kickmic_kick_snoff_vl4_rr1.flac", 0.6, 0.15),
    ("dr_snare", VIRT + "mid/snare/mid_snare_center_vl30.flac", 0.5, 0.15),
    ("dr_xstick", VIRT + "mid/snare/mid_snare_crossstick_vl12.flac", 0.35, 0.1),
    ("dr_hat", VIRT + "mid/hh/mid_hh_closed_vl3_rr1.flac", 0.25, 0.08),
    ("dr_ohat", VIRT + "mid/hh/mid_hh_open_vl3_rr1.flac", 0.9, 0.4),
    ("dr_ride", VIRT + "mid/ride/mid_ride_ride_vl2_rr1.flac", 1.6, 0.6),
    # 같은 킷을 lo-fi 마이크 하나로 녹음한 것 (힙합)
    ("dr_lkick", VIRT + "lofi/kick/lofi_kick_snoff_vl4_rr1.flac", 0.6, 0.15),
    ("dr_lsnare", VIRT + "lofi/snare/lofi_snare_center_vl30.flac", 0.5, 0.15),
    ("dr_lhat", VIRT + "lofi/hh/lofi_hh_closed_vl3_rr1.flac", 0.25, 0.08),
    ("dr_lohat", VIRT + "lofi/hh/lofi_hh_open_vl3_rr1.flac", 0.7, 0.3),
    # 재즈 브러시 (Karoryfer Swirly Drums)
    ("dr_brush", SWIRLY + "snare_main/snare_hit_vl8_rr1_top.wav", 0.6, 0.2),
    ("dr_stir", SWIRLY + "snare_stir/stir_dl2_rr1.wav", 2.0, 0.6),
    ("dr_bride", SWIRLY + "ride/ride_vl8_rr1.wav", 1.6, 0.6),
    ("dr_bhat", SWIRLY + "hat_closed/hh_closed_vl8_rr1.wav", 0.3, 0.1),
    # 전자 드럼 (stargate-sample-pack, 팝)
    ("dr_ekick", STAR + "fugue-state-audio/drums/kicks/x0xproc1-kick.wav", 0.42, 0.08),
    ("dr_eclap", STAR + "fugue-state-audio/drums/claps/x0xproc1-clap.wav", 0.5, 0.15),
    ("dr_ehat", STAR + "fugue-state-audio/drums/hihats/x0xproc1-hatclsd.wav", 0.19, 0.05),
    ("dr_eohat", STAR + "fugue-state-audio/drums/hihats/x0xproc1-hatopen.wav", 0.53, 0.2),
    # 셰이커, 탬버린, 박수 (VCSL)
    ("dr_shaker", VCSL + "Idiophones/Struck%20Idiophones/Shaker%2C%20Small/Mid_ShakerDouble_Down_rr1.wav", 0.27, 0.06),
    ("dr_tamb", VCSL + "Idiophones/Struck%20Idiophones/Tambourine%201/Tamb1_Hit_v2_rr1_Mid.wav", 0.6, 0.25),
    ("dr_clap", VCSL + "Idiophones/Struck%20Idiophones/Claps/Clap_rr1.wav", 0.5, 0.15),
]

RATE = 32000
# 24비트 스테레오 48kHz 기준 초당 288,000바이트. 길이 + 0.8초 + 헤더 여유만큼만 받는다(FLAC 은 더 작다).
BYTES_PER_SEC = 48000 * 2 * 4


def fetch(url: str, path: str, seconds: float) -> None:
    if os.path.exists(path) and os.path.getsize(path) > 0:
        return
    want = int((seconds + 0.8) * BYTES_PER_SEC) + 65536
    req = urllib.request.Request(url, headers={"Range": f"bytes=0-{want - 1}", "User-Agent": "campus-soundwalk-sample-fetch"})
    with urllib.request.urlopen(req, timeout=60) as r, open(path, "wb") as f:
        f.write(r.read())


def convert(src: str, dst: str, seconds: float, fade: float) -> None:
    af = f"atrim=0:{seconds},afade=t=in:st=0:d=0.002,afade=t=out:st={max(0.0, seconds - fade):.3f}:d={fade}"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", src, "-ac", "1", "-ar", str(RATE), "-sample_fmt", "s16", "-af", af, dst],
                   check=True)


def normalize(path: str, peak_db: float = -1.0) -> float:
    """최대 진폭을 peak_db 로 맞춘다. 원래 최대값(0..1)을 돌려준다."""
    with wave.open(path, "rb") as w:
        params = w.getparams()
        data = array.array("h", w.readframes(w.getnframes()))
    peak = max((abs(x) for x in data), default=0)
    if peak == 0:
        return 0.0
    gain = (10 ** (peak_db / 20) * 32767) / peak
    out = array.array("h", (max(-32768, min(32767, int(round(x * gain)))) for x in data))
    with wave.open(path, "wb") as w:
        w.setparams(params)
        w.writeframes(out.tobytes())
    return peak / 32767


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--raw", required=True, help="원본을 받을 폴더(임시)")
    ap.add_argument("--out", required=True, help="변환 결과 폴더(app/src/main/res/raw)")
    a = ap.parse_args()
    os.makedirs(a.raw, exist_ok=True)
    os.makedirs(a.out, exist_ok=True)
    failed = []
    for name, url, seconds, fade in SAMPLES:
        ext = os.path.splitext(urllib.parse.urlparse(url).path)[1]
        src = os.path.join(a.raw, name + ext)
        dst = os.path.join(a.out, name + ".wav")
        try:
            fetch(url, src, seconds)
            convert(src, dst, seconds, fade)
            p = normalize(dst)
            print(f"ok   {name:10s} {os.path.getsize(dst) / 1024:6.0f} KB  원래 최대 {p:.2f}")
        except Exception as e:  # 하나가 실패해도 나머지는 계속한다(엔진은 없는 샘플을 합성으로 대신한다)
            failed.append(name)
            print(f"FAIL {name}: {e}", file=sys.stderr)
    total = sum(os.path.getsize(os.path.join(a.out, f)) for f in os.listdir(a.out) if f.endswith(".wav"))
    print(f"합계 {total / 1024 / 1024:.2f} MB, 실패 {len(failed)}개 {failed}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
