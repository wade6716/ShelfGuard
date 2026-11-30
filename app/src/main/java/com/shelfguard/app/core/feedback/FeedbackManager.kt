package com.shelfguard.app.core.feedback

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import com.shelfguard.app.core.util.ExpiryCalculator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class FeedbackMode(val label: String) {
    VOICE("语音"),
    BEEP_ONLY("滴声"),
    SILENT_VIBRATE("静音")
}

@Singleton
class FeedbackManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs = context.getSharedPreferences("shelfguard_feedback", Context.MODE_PRIVATE)
    private var toneGenerator: ToneGenerator? = null
    private var vibrator: Vibrator? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    private val _feedbackModeFlow = MutableStateFlow(loadFeedbackMode())
    val feedbackModeFlow: StateFlow<FeedbackMode> = _feedbackModeFlow.asStateFlow()

    init {
        initAudioAndHaptics()
        initTts()
    }

    private fun loadFeedbackMode(): FeedbackMode {
        val raw = prefs.getString("feedback_mode", FeedbackMode.VOICE.name)
        return try {
            FeedbackMode.valueOf(raw ?: FeedbackMode.VOICE.name)
        } catch (_: Exception) {
            FeedbackMode.VOICE
        }
    }

    fun setFeedbackMode(mode: FeedbackMode) {
        prefs.edit().putString("feedback_mode", mode.name).apply()
        _feedbackModeFlow.value = mode
        if (mode != FeedbackMode.VOICE) {
            tts?.stop()
        }
    }

    fun cycleFeedbackMode(): FeedbackMode {
        val modes = FeedbackMode.values()
        val next = modes[(_feedbackModeFlow.value.ordinal + 1) % modes.size]
        setFeedbackMode(next)
        vibrate(25)
        return next
    }

    private fun initAudioAndHaptics() {
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
        } catch (_: Exception) {
            // ToneGenerator initialization failure fallback
        }

        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun initTts() {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.CHINA)
                isTtsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED
            }
        }
    }

    private var lastBarcodeBeepTime = 0L

    fun playKeyTap() {
        vibrate(15)
    }

    fun playOcrDetectedHint() {
        if (_feedbackModeFlow.value != FeedbackMode.SILENT_VIBRATE) {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_PROMPT, 70)
            } catch (_: Throwable) {}
        }
        vibrate(25)
    }

    fun playBarcodeBeep() {
        val now = System.currentTimeMillis()
        if (now - lastBarcodeBeepTime < 450L) return
        lastBarcodeBeepTime = now
        if (_feedbackModeFlow.value != FeedbackMode.SILENT_VIBRATE) {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
            } catch (_: Throwable) {}
        }
        vibrate(30)
    }

    fun playSuccessCommit() {
        if (_feedbackModeFlow.value != FeedbackMode.SILENT_VIBRATE) {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 120)
            } catch (_: Throwable) {}
        }
        vibrate(70)
    }

    fun playWarningAlert() {
        if (_feedbackModeFlow.value != FeedbackMode.SILENT_VIBRATE) {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
            } catch (_: Throwable) {}
        }
        vibratePattern(longArrayOf(0, 120, 80, 160))
    }

    fun playExpiredAlert() {
        if (_feedbackModeFlow.value != FeedbackMode.SILENT_VIBRATE) {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 400)
            } catch (_: Exception) {}
        }
        vibratePattern(longArrayOf(0, 300, 100, 400))
    }

    fun speak(text: String) {
        if (_feedbackModeFlow.value != FeedbackMode.VOICE || !isTtsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "SHELFGUARD_TTS_ID")
    }

    fun speakCommitSuccess(dateSpeechText: String) {
        speak("$dateSpeechText，合格")
    }

    fun speakCommitTier(
        expirySpeechText: String,
        tier: ExpiryCalculator.ExpiryTier,
        daysRemaining: Long
    ) {
        val msg = when (tier) {
            ExpiryCalculator.ExpiryTier.NORMAL -> "$expirySpeechText，合格"
            ExpiryCalculator.ExpiryTier.YELLOW -> "已入打折期，剩${daysRemaining}天"
            ExpiryCalculator.ExpiryTier.ORANGE -> "注意，已达临期下架线，仅剩${daysRemaining}天"
            ExpiryCalculator.ExpiryTier.RED -> "警报，已过期"
        }
        speak(msg)
    }

    fun speakExpiredAlert() {
        speak("警报，已过期")
    }

    private fun vibrate(durationMs: Long) {
        vibrator?.let { v ->
            if (v.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(durationMs)
                }
            }
        }
    }

    private fun vibratePattern(timings: LongArray) {
        vibrator?.let { v ->
            if (v.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createWaveform(timings, -1))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(timings, -1)
                }
            }
        }
    }

    fun release() {
        toneGenerator?.release()
        toneGenerator = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
