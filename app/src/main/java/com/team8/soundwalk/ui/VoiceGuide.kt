package com.team8.soundwalk.ui

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * 걷는 중 상태를 말과 진동으로 알려 준다(시각장애 사용자 지원, FR-UI-05).
 * 말하기는 안드로이드 TTS 를 쓰고, 준비가 안 됐거나 한국어 음성이 없으면 조용히 건너뛴다.
 */
class VoiceGuide(context: Context) {
    private val app = context.applicationContext
    private var ready = false
    private var tts: TextToSpeech? = TextToSpeech(app) { status ->
        val t = tts
        ready = status == TextToSpeech.SUCCESS && t != null &&
            t.setLanguage(Locale.KOREAN).let { it != TextToSpeech.LANG_MISSING_DATA && it != TextToSpeech.LANG_NOT_SUPPORTED }
    }

    /** 앞의 말을 끊고 바로 말한다(상태가 빨리 바뀌므로 쌓아 두지 않는다). */
    fun speak(text: String) {
        if (ready) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "guide")
    }

    fun vibrate(ms: Long = 70) {
        runCatching {
            val v = app.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
