package com.team8.soundwalk.music

import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 악기 원샷 샘플 묶음. 안드로이드 API 를 쓰지 않아 단위 테스트와 PC 렌더에서도 그대로 쓴다.
 *
 * 음높이가 있는 악기는 여러 기준음(zone) 가운데 목표 음에 가장 가까운 것을 골라, 재생 속도를
 * r = 2^((목표음 - 기준음)/12) 로 바꿔 원하는 음을 낸다(인접 샘플 선형 보간). 드럼은 기준음 하나만 둔다.
 */
class SampleBank(private val samples: Map<String, List<Zone>>) {
    /** [rootMidi] 음으로 녹음된 PCM(-1..1, 모노, [rate]Hz). 조율 편차가 있으면 소수로 적는다(예: 39.86). */
    class Zone(val rootMidi: Double, val pcm: FloatArray, val rate: Int)

    fun has(name: String) = samples[name]?.isNotEmpty() == true
    val names: Set<String> get() = samples.keys

    /** 목표 음 [midi] 에 가장 가까운 기준음. 같은 거리면 낮은 쪽(위로 올려 재생하면 고역이 덜 깎인다). */
    fun zone(name: String, midi: Double): Zone? =
        samples[name]?.minWithOrNull(compareBy<Zone>({ kotlin.math.abs(it.rootMidi - midi) }, { it.rootMidi }))

    companion object {
        /**
         * [SampleManifest.ENTRIES] 를 [open] 으로 읽는다. 읽지 못한 파일은 건너뛴다(그 악기는 합성으로 대신한다).
         * 음높이 악기는 기준음마다 녹음 크기가 달라(예: 일렉 베이스 28 과 33 이 4dB 차이) 앞 0.4초 RMS 를 같게 맞춘다.
         * 그래야 선율이 기준음 경계를 넘을 때 소리 크기가 튀지 않는다.
         */
        fun load(open: (resName: String) -> InputStream?): SampleBank {
            val map = HashMap<String, MutableList<Zone>>()
            for (e in SampleManifest.ENTRIES) {
                val (pcm, rate) = runCatching { open(e.file)?.use { Wav.read(it) } }.getOrNull() ?: continue
                if (pcm.isEmpty()) continue
                if (e.file.startsWith("dr_").not()) {
                    val n = minOf(pcm.size, (rate * 0.4f).toInt()).coerceAtLeast(1)
                    var s = 0.0
                    for (i in 0 until n) s += pcm[i] * pcm[i]
                    val g = (PITCHED_RMS / kotlin.math.sqrt(s / n).coerceAtLeast(1e-4)).toFloat().coerceAtMost(4f)
                    for (i in pcm.indices) pcm[i] *= g
                }
                map.getOrPut(e.instrument) { ArrayList() } += Zone(e.rootMidi, pcm, rate)
            }
            return SampleBank(map)
        }

        private const val PITCHED_RMS = 0.12

        /** PC(단위 테스트, 렌더)에서 `app/src/main/res/raw` 같은 폴더에서 읽는다. */
        fun fromDir(dir: File): SampleBank = load { name -> File(dir, "$name.wav").takeIf { it.exists() }?.inputStream() }
    }
}

/** 앱에 들어 있는 샘플 목록(`res/raw`). 출처는 docs/CREDITS_audio.md, 만드는 방법은 tools/fetch_samples.py. */
object SampleManifest {
    class Entry(val instrument: String, val file: String, val rootMidi: Double)

    private fun pitched(inst: String, prefix: String, vararg roots: Int, tune: Double = 0.0) =
        roots.map { Entry(inst, "${prefix}_$it", it + tune) }

    private fun hit(inst: String, file: String) = Entry(inst, file, 60.0)

    val ENTRIES: List<Entry> =
        pitched("piano", "pno", 36, 48, 54, 60, 66, 72) +
            pitched("ep", "ep", 45, 55, 62, 71) +
            // Martin HD28 샘플은 측정해 보니 평균 약 7~14 cent 낮다.
            pitched("guitar", "gtr", 40, 46, 52, 58, 64, 71, tune = -0.1) +
            pitched("ubass", "ubass", 31, 38, 45, 52, tune = 0.08) +
            pitched("ebass", "ebass", 28, 33, 45) +
            pitched("sax", "sax", 54, 60, 66, 72) +
            pitched("strings", "str", 43, 50, 62, 69) +
            listOf(
                hit("kick", "dr_kick"), hit("snare", "dr_snare"), hit("xstick", "dr_xstick"),
                hit("hat", "dr_hat"), hit("ohat", "dr_ohat"), hit("ride", "dr_ride"),
                hit("lkick", "dr_lkick"), hit("lsnare", "dr_lsnare"), hit("lhat", "dr_lhat"), hit("lohat", "dr_lohat"),
                hit("brush", "dr_brush"), hit("stir", "dr_stir"), hit("bride", "dr_bride"), hit("bhat", "dr_bhat"),
                hit("ekick", "dr_ekick"), hit("eclap", "dr_eclap"), hit("ehat", "dr_ehat"), hit("eohat", "dr_eohat"),
                hit("shaker", "dr_shaker"), hit("tamb", "dr_tamb"), hit("clap", "dr_clap"),
            )
}

/** 작은 WAV 리더·라이터. PCM 16/24비트·32비트 실수, 모노/스테레오(평균해 모노). 헤더를 44바이트로 가정하지 않고 청크를 찾는다. */
object Wav {
    fun read(input: InputStream): Pair<FloatArray, Int> {
        val bytes = input.readBytes()
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(bytes.size > 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" && String(bytes, 8, 4, Charsets.US_ASCII) == "WAVE") { "WAV 아님" }
        var pos = 12
        var channels = 1; var rate = 44100; var bits = 16; var format = 1
        var dataOff = -1; var dataLen = 0
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val len = b.getInt(pos + 4)
            val body = pos + 8
            if (id == "fmt ") {
                format = b.getShort(body).toInt() and 0xFFFF
                channels = b.getShort(body + 2).toInt()
                rate = b.getInt(body + 4)
                bits = b.getShort(body + 14).toInt()
            } else if (id == "data") {
                dataOff = body; dataLen = minOf(len.toLong().coerceAtLeast(0), (bytes.size - body).toLong()).toInt()
                break
            }
            if (len < 0) break
            pos = body + len + (len and 1)
        }
        require(dataOff >= 0) { "data 청크 없음" }
        val float = format == 3 || (format == 0xFFFE && bits == 32)
        require(bits == 16 || bits == 24 || (bits == 32 && float)) { "지원하지 않는 형식($format, $bits 비트)" }
        val bps = bits / 8
        val frames = dataLen / (bps * channels)
        val out = FloatArray(frames)
        for (f in 0 until frames) {
            var acc = 0f
            for (c in 0 until channels) {
                val o = dataOff + (f * channels + c) * bps
                acc += when {
                    bits == 16 -> b.getShort(o) / 32768f
                    bits == 24 -> ((bytes[o].toInt() and 0xFF) or ((bytes[o + 1].toInt() and 0xFF) shl 8) or (bytes[o + 2].toInt() shl 16)) / 8388608f
                    else -> b.getFloat(o)
                }
            }
            out[f] = acc / channels
        }
        return out to rate
    }

    /** 16비트 PCM WAV 쓰기. [pcm] 은 채널이 섞여(interleave) 있다. */
    fun write16(out: java.io.OutputStream, pcm: FloatArray, rate: Int, channels: Int) {
        val n = pcm.size
        val b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt(36 + n * 2).put("WAVE".toByteArray(Charsets.US_ASCII))
        b.put("fmt ".toByteArray(Charsets.US_ASCII)).putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate)
            .putInt(rate * channels * 2).putShort((channels * 2).toShort()).putShort(16)
        b.put("data".toByteArray(Charsets.US_ASCII)).putInt(n * 2)
        for (x in pcm) b.putShort((x.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        out.write(b.array())
    }
}
