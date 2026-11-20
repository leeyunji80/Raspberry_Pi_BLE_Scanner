package com.team8.soundwalk.music

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.team8.soundwalk.mock.Campus
import com.team8.soundwalk.mock.MockSensor
import kotlin.concurrent.thread

/** 센서 값 → 0..1 음악 변수. 이름은 [SynthCore] 가 읽는 것과 같다. */
object MusicParams {
    private fun c(v: Float) = v.coerceIn(0f, 1f)

    fun of(s: MockSensor, campus: Campus, tempo: Float = 0.5f): Map<String, Float> = mapOf(
        "temp" to c((s.temp - 3f) / 18f),
        "diff" to c(0.5f + (s.temp - campus.average) / 8f),
        "trend" to c(0.5f + s.d1h / 2f),
        "rank" to if (campus.sensors.size > 1) c(1f - (campus.rank(s.id) - 1f) / (campus.sensors.size - 1f)) else 0.5f,
        "hum" to if (s.hum >= 0) c(s.hum / 100f) else 0.5f,
        "stale" to if (!s.usable) 1f else c(s.staleHours / 6f),
        "tempo" to c(tempo),
    )

    /** 여러 센서의 변수를 level 로 가중 평균한다. level 이 모두 0 이면 캠퍼스 평균에 가까운 값. */
    fun blend(parts: List<Pair<Map<String, Float>, Float>>): Map<String, Float> {
        val total = parts.sumOf { it.second.toDouble() }.toFloat()
        if (parts.isEmpty() || total < 0.01f) return parts.firstOrNull()?.first ?: emptyMap()
        val keys = parts.flatMap { it.first.keys }.toSet()
        return keys.associateWith { k -> parts.sumOf { (m, w) -> ((m[k] ?: 0.5f) * w).toDouble() }.toFloat() / total }
    }
}

/**
 * [SynthCore] 를 AudioTrack 으로 실시간 재생하는 엔진. 다른 구현(박종은 님 모듈)으로 바꿀 때는 [MusicEngine] 만 지키면 된다.
 * 전화 등으로 오디오 포커스를 잃으면 소리를 멈췄다가 돌려받으면 이어 간다(EX-13).
 */
class SynthMusicEngine(private val context: Context) : MusicEngine {
    private val core = SynthCore(SAMPLE_RATE)
    private var track: AudioTrack? = null
    private var worker: Thread? = null
    @Volatile private var running = false
    private var focus: AudioFocusRequest? = null

    val isRunning get() = running
    val genre get() = core.genre

    override fun start(genre: String) {
        core.genre = genre
        if (running) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(ATTRS)
            .setOnAudioFocusChangeListener { change ->
                core.muted = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT || change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
            }.build()
        am.requestAudioFocus(focus!!)

        val min = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(ATTRS)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(min, 4096) * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        running = true
        t.play()
        worker = thread(name = "synth", isDaemon = true) {
            val f = FloatArray(BLOCK)
            val s = ShortArray(BLOCK)
            while (running) {
                core.render(f, BLOCK)
                for (i in 0 until BLOCK) s[i] = (f[i] * 32000f).toInt().coerceIn(-32768, 32767).toShort()
                t.write(s, 0, BLOCK)
            }
        }
    }

    override fun stop() {
        if (!running) return
        running = false
        worker?.join(500)
        worker = null
        track?.run { try { stop() } catch (_: IllegalStateException) {}; release() }
        track = null
        focus?.let { (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(it) }
        focus = null
        core.levels = emptyMap()
    }

    override fun updateLevels(levels: Map<String, Float>) { core.levels = levels }
    override fun updateParams(params: Map<String, Float>) { core.params = params }
    fun setVolume(percent: Int) { core.volume = (percent / 100f).coerceIn(0f, 1f) }
    fun setGenre(genre: String) { core.genre = genre }

    private companion object {
        const val SAMPLE_RATE = 22050
        const val BLOCK = 1024
        val ATTRS: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    }
}

/** 앱 전체가 공유하는 엔진 하나. 걷기와 미리 듣기가 동시에 소리 내지 않도록 한다. */
object Music {
    private var engine: SynthMusicEngine? = null
    fun get(context: Context): SynthMusicEngine =
        engine ?: SynthMusicEngine(context.applicationContext).also { engine = it }
}
