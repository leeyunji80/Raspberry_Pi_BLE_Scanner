package com.team8.soundwalk.music

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process
import android.util.Log
import kotlin.concurrent.thread

/** 음악에 들어가는 현재 구역의 측정·파생 값(6.6절 "음악 생성 모듈에 들어가는 변수"). 모르면 null. */
data class MusicInput(
    /** 보정한 현재 구역 온도(℃) */
    val tempC: Float?,
    /** CO2 또는 eCO2(ppm) */
    val co2: Int?,
    /** 현재 구역 온도 - 캠퍼스 평균(℃) */
    val diffC: Float?,
    /** 최근 1시간 온도 변화(℃) */
    val d1hTemp: Float?,
    /** 최근 1시간 CO2 변화(ppm) */
    val d1hCo2: Int?,
    /** 온도 순위(1 = 가장 따뜻함) */
    val rank: Int,
    val sensorCount: Int,
    /** 오늘 일교차(℃) */
    val dailyRange: Float?,
    /** 오래된 데이터(fresh=false 또는 1시간 초과) */
    val stale: Boolean,
    /** 걷는 속도(m/s). 위치를 못 얻으면 null → 장르 중간 BPM */
    val speedMps: Float?,
    /** 0~23 */
    val hour: Int,
)

/** 측정값 → 0..1 음악 변수(DP-5). 수치는 안전 기준이 아니라 13주차 실측 후 튜닝할 초기 음악 설계값이다. */
object MusicParams {
    private fun c(v: Float) = v.coerceIn(0f, 1f)

    /** ±0.5℃ 기준 3단계: 0=낮음/하행, 0.5=중립/유지, 1=높음/상행 */
    fun threeLevel(v: Float?, threshold: Float = 0.5f): Float = when {
        v == null -> 0.5f
        v > threshold -> 1f
        v < -threshold -> 0f
        else -> 0.5f
    }

    /** 온도 순위를 상·중·하 3단계로(SG-6). 1 이 가장 따뜻하다. */
    fun rankTier(rank: Int, count: Int): Float {
        if (count <= 1) return 0.5f
        val pos = (rank - 1).toFloat() / (count - 1) // 0 = 1위
        return when {
            pos < 1f / 3 -> 1f
            pos < 2f / 3 -> 0.5f
            else -> 0f
        }
    }

    /** 시간대(SG-13): 아침 05~11, 낮 11~18, 저녁 18~22, 밤 22~05 */
    fun timeOfDay(hour: Int): Float = when (hour) {
        in 5 until 11 -> 0f
        in 11 until 18 -> 1f / 3
        in 18 until 22 -> 2f / 3
        else -> 1f
    }

    fun of(i: MusicInput): Map<String, Float> = mapOf(
        "temp" to (i.tempC?.let { c(it / 30f) } ?: 0.5f),
        "diff" to threeLevel(i.diffC),
        "trend" to threeLevel(i.d1hTemp),
        "co2" to (i.co2?.let { c((it - 400f) / 1600f) } ?: 0.3f),
        // CO2 변화는 부호만 쓴다(SG-7). 측정 잡음을 피하려고 ±20ppm 안은 유지로 본다.
        "co2trend" to threeLevel(i.d1hCo2?.toFloat(), 20f),
        "rank" to rankTier(i.rank, i.sensorCount),
        "range" to (i.dailyRange?.let { c(it / 15f) } ?: 0.5f),
        "tempo" to (i.speedMps?.let { c(it / 2f) } ?: 0.5f),
        "tod" to timeOfDay(i.hour),
        "stale" to if (i.stale) 1f else 0f,
    )
}

/**
 * [SynthCore] 를 AudioTrack(44,100Hz 스테레오 PCM)으로 실시간 재생하는 엔진.
 * 악기 샘플(res/raw, [SampleManifest])은 만들 때 다른 스레드에서 읽어 넣는다. 다 읽기 전에는 합성음으로 소리 낸다.
 * 전화·다른 앱 때문에 오디오 포커스를 잃으면 [onFocusLost] 를 불러 앱이 일시정지하게 한다.
 * 포커스가 돌아와도 자동으로 다시 재생하지 않는다(사용자가 재개 버튼을 눌러야 한다).
 * 알림음처럼 잠깐 줄이라는 요청(CAN_DUCK)은 [SynthCore.duck] 으로 줄였다가 포커스가 돌아오면 원래 크기로 되돌린다.
 */
class SynthMusicEngine(private val context: Context) : MusicEngine {
    private val core = SynthCore(SAMPLE_RATE)
    private var track: AudioTrack? = null
    private var worker: Thread? = null
    @Volatile private var running = false
    private var focus: AudioFocusRequest? = null

    /** 오디오 포커스를 잃었을 때 부른다(메인 스레드가 아닐 수 있다). */
    @Volatile var onFocusLost: (() -> Unit)? = null

    val isRunning get() = running
    val genre get() = core.genre
    val bpm get() = core.bpm()
    /** 악기 샘플을 다 읽었는가 */
    val samplesReady get() = core.bank != null

    init {
        thread(name = "samples", isDaemon = true) {
            val res = context.resources
            core.bank = runCatching {
                SampleBank.load { name ->
                    @SuppressLint("DiscouragedApi")
                    val id = res.getIdentifier(name, "raw", context.packageName)
                    if (id == 0) null else res.openRawResource(id)
                }
            }.onFailure { Log.w("Soundwalk", "악기 샘플을 읽지 못해 합성음으로 재생합니다", it) }.getOrNull()
        }
    }

    override fun start(genre: String) {
        core.genre = genre
        if (running) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(ATTRS)
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                        core.muted = true
                        onFocusLost?.invoke()
                    }
                    // 2026-12-01: 예전에는 volume 에 0.5 를 곱하기만 해서 알림이 올 때마다 소리가 반씩 줄고 돌아오지 않았다.
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> core.duck = DUCK
                    AudioManager.AUDIOFOCUS_GAIN -> core.duck = 1f
                }
            }.build()
        am.requestAudioFocus(focus!!)

        val min = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(ATTRS)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(min, BLOCK * 4) * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        core.muted = false
        core.duck = 1f
        running = true
        t.play()
        worker = thread(name = "synth", isDaemon = true) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val f = FloatArray(BLOCK * 2)
            val s = ShortArray(BLOCK * 2)
            while (running) {
                core.renderStereo(f, BLOCK)
                for (i in s.indices) s[i] = (f[i] * 32000f).toInt().coerceIn(-32768, 32767).toShort()
                t.write(s, 0, s.size)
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
        core.hold = 0f
        core.duck = 1f
    }

    override fun updateLevels(levels: Map<String, Float>) { core.levels = levels }
    override fun updateParams(params: Map<String, Float>) { core.params = params }
    fun setVolume(percent: Int) { core.volume = (percent / 100f).coerceIn(0f, 1f) }
    fun setGenre(genre: String) { core.genre = genre }
    /** 센서가 끊겨도 유지할 크기(QR-01). 0 이면 센서가 안 들릴 때 무음. */
    fun setHold(level: Float) { core.hold = level }

    private companion object {
        const val SAMPLE_RATE = 44100
        const val BLOCK = 1024
        /** 알림음이 겹칠 때 줄이는 배율(약 -9dB) */
        const val DUCK = 0.35f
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
