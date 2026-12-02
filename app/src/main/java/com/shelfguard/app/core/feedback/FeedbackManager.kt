package com.shelfguard.app.core.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import com.shelfguard.app.core.util.ExpiryCalculator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ttsLock = Any()

    private var toneGenerator: ToneGenerator? = null
    private var vibrator: Vibrator? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private val isInitializingTts = AtomicBoolean(false)
    private val utteranceCounter = AtomicLong(0L)

    private var pendingSpeechText: String? = null
    private var pendingSpeechAtMs: Long = 0L
    private var pendingSpeakRunnable: Runnable? = null

    private val speechAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val speechParams = Bundle().apply {
        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
    }

    private val _feedbackModeFlow = MutableStateFlow(loadFeedbackMode())
    val feedbackModeFlow: StateFlow<FeedbackMode> = _feedbackModeFlow.asStateFlow()

    private val _ttsStatusFlow = MutableStateFlow(TtsEngineStatus.INITIALIZING)
    val ttsStatusFlow: StateFlow<TtsEngineStatus> = _ttsStatusFlow.asStateFlow()

    init {
        initAudioAndHaptics()
        ensureTtsInitialized()
    }

    private fun loadFeedbackMode(): FeedbackMode {
        val raw = prefs.getString("feedback_mode", FeedbackMode.VOICE.name)
        return try {
            FeedbackMode.valueOf(raw ?: FeedbackMode.VOICE.name)
        } catch (_: Exception) {
            FeedbackMode.VOICE
        }
    }

    fun setFeedbackMode(mode: FeedbackMode, announceIfVoice: Boolean = false) {
        prefs.edit().putString("feedback_mode", mode.name).apply()
        _feedbackModeFlow.value = mode
        if (mode != FeedbackMode.VOICE) {
            cancelScheduledSpeech()
            synchronized(ttsLock) {
                pendingSpeechText = null
                pendingSpeechAtMs = 0L
                try {
                    tts?.stop()
                } catch (_: Throwable) {
                }
            }
        } else {
            if (!isTtsReady) {
                ensureTtsInitialized()
            }
            if (announceIfVoice) {
                speak(FeedbackSpeechFormatter.voiceModeEnabledPrompt())
            }
        }
    }

    fun cycleFeedbackMode(): FeedbackMode {
        val modes = FeedbackMode.values()
        val next = modes[(_feedbackModeFlow.value.ordinal + 1) % modes.size]
        setFeedbackMode(next, announceIfVoice = next == FeedbackMode.VOICE)
        vibrate(25)
        return next
    }

    fun isMediaVolumeMuted(): Boolean {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
        } catch (_: Throwable) {
            false
        }
    }

    fun retryTtsInit(announceOnReady: Boolean = false) {
        if (announceOnReady && _feedbackModeFlow.value == FeedbackMode.VOICE) {
            synchronized(ttsLock) {
                pendingSpeechText = FeedbackSpeechFormatter.voiceModeEnabledPrompt()
                pendingSpeechAtMs = System.currentTimeMillis()
            }
        }
        synchronized(ttsLock) {
            isTtsReady = false
        }
        isInitializingTts.set(false)
        ensureTtsInitialized()
    }

    private fun initAudioAndHaptics() {
        toneGenerator = try {
            ToneGenerator(AudioManager.STREAM_MUSIC, 100)
        } catch (_: Exception) {
            try {
                ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
            } catch (_: Exception) {
                null
            }
        }

        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun ensureTtsInitialized() {
        if (!isInitializingTts.compareAndSet(false, true)) return
        _ttsStatusFlow.value = TtsEngineStatus.INITIALIZING
        initTtsWithEngine(
            preferredEnginePackage = null,
            remainingEngines = emptyList(),
            triedEngines = emptySet(),
            discoveredFallbackEngines = false
        )
    }

    private fun initTtsWithEngine(
        preferredEnginePackage: String?,
        remainingEngines: List<String>,
        triedEngines: Set<String>,
        discoveredFallbackEngines: Boolean
    ) {
        val previousTts: TextToSpeech?
        synchronized(ttsLock) {
            previousTts = tts
            tts = null
            isTtsReady = false
        }
        if (previousTts != null) {
            try {
                previousTts.stop()
                previousTts.shutdown()
            } catch (_: Throwable) {
            }
        }

        var createdEngine: TextToSpeech? = null
        val listener = TextToSpeech.OnInitListener { status ->
            val engine = createdEngine
            if (status == TextToSpeech.SUCCESS && engine != null) {
                try {
                    engine.setAudioAttributes(speechAudioAttributes)
                } catch (_: Throwable) {
                }
                if (selectBestChineseLanguage(engine)) {
                    try {
                        engine.setSpeechRate(FeedbackSpeechFormatter.DEFAULT_SPEECH_RATE)
                    } catch (_: Throwable) {
                    }
                    val flushText: String?
                    synchronized(ttsLock) {
                        isTtsReady = true
                        val now = System.currentTimeMillis()
                        flushText = if (FeedbackSpeechFormatter.isPendingSpeechValid(pendingSpeechAtMs, now)) {
                            pendingSpeechText
                        } else {
                            null
                        }
                        pendingSpeechText = null
                        pendingSpeechAtMs = 0L
                    }
                    _ttsStatusFlow.value = TtsEngineStatus.READY
                    isInitializingTts.set(false)
                    if (!flushText.isNullOrBlank() && _feedbackModeFlow.value == FeedbackMode.VOICE) {
                        mainHandler.post {
                            speakImmediate(flushText)
                        }
                    }
                    return@OnInitListener
                }
            }

            // Default engine or selected language failed: try other installed TTS engines once each.
            val currentPkg = preferredEnginePackage ?: runCatching { engine?.defaultEngine }.getOrNull()
            val updatedTried = if (currentPkg.isNullOrBlank()) triedEngines else triedEngines + currentPkg

            val candidateQueue = if (!discoveredFallbackEngines && engine != null) {
                runCatching {
                    engine.engines
                        .mapNotNull { it.name?.takeIf { name -> name.isNotBlank() } }
                        .filter { it !in updatedTried }
                }.getOrDefault(emptyList())
            } else {
                remainingEngines.filter { it !in updatedTried }
            }

            if (candidateQueue.isNotEmpty()) {
                val nextPkg = candidateQueue.first()
                val rest = candidateQueue.drop(1)
                mainHandler.post {
                    initTtsWithEngine(
                        preferredEnginePackage = nextPkg,
                        remainingEngines = rest,
                        triedEngines = updatedTried,
                        discoveredFallbackEngines = true
                    )
                }
            } else {
                synchronized(ttsLock) {
                    isTtsReady = false
                }
                _ttsStatusFlow.value = TtsEngineStatus.UNAVAILABLE
                isInitializingTts.set(false)
            }
        }

        try {
            createdEngine = if (preferredEnginePackage.isNullOrBlank()) {
                TextToSpeech(context, listener)
            } else {
                TextToSpeech(context, listener, preferredEnginePackage)
            }
            synchronized(ttsLock) {
                tts = createdEngine
            }
        } catch (_: Throwable) {
            _ttsStatusFlow.value = TtsEngineStatus.UNAVAILABLE
            isInitializingTts.set(false)
        }
    }

    private fun selectBestChineseLanguage(engine: TextToSpeech): Boolean {
        for (locale in FeedbackSpeechFormatter.buildPreferredChineseLocales()) {
            val res = try {
                engine.setLanguage(locale)
            } catch (_: Throwable) {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
            if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                return true
            }
        }
        return false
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

    fun speak(text: String, delayMs: Long = 0L) {
        if (_feedbackModeFlow.value != FeedbackMode.VOICE || text.isBlank()) return

        cancelScheduledSpeech()

        val ready: Boolean
        synchronized(ttsLock) {
            ready = isTtsReady && tts != null
            if (!ready) {
                pendingSpeechText = text
                pendingSpeechAtMs = System.currentTimeMillis()
            }
        }
        if (!ready) {
            ensureTtsInitialized()
            return
        }

        if (delayMs > 0L) {
            val runnable = Runnable {
                if (_feedbackModeFlow.value == FeedbackMode.VOICE) {
                    speakImmediate(text)
                }
            }
            pendingSpeakRunnable = runnable
            mainHandler.postDelayed(runnable, delayMs)
        } else {
            speakImmediate(text)
        }
    }

    private fun speakImmediate(text: String) {
        val engine: TextToSpeech?
        val ready: Boolean
        synchronized(ttsLock) {
            engine = tts
            ready = isTtsReady
        }
        if (engine == null || !ready || _feedbackModeFlow.value != FeedbackMode.VOICE) return

        val utteranceId = "SHELFGUARD_TTS_${utteranceCounter.incrementAndGet()}"
        val res = try {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, speechParams, utteranceId)
        } catch (_: Throwable) {
            TextToSpeech.ERROR
        }
        if (res == TextToSpeech.ERROR) {
            synchronized(ttsLock) {
                isTtsReady = false
                pendingSpeechText = text
                pendingSpeechAtMs = System.currentTimeMillis()
            }
            ensureTtsInitialized()
        }
    }

    private fun cancelScheduledSpeech() {
        pendingSpeakRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingSpeakRunnable = null
    }

    fun speakBarcodeScannedExisting(isExpOnly: Boolean) {
        speak(FeedbackSpeechFormatter.barcodeScannedExistingPrompt(isExpOnly), delayMs = 100L)
    }

    fun speakBarcodeScannedNewSku() {
        speak(FeedbackSpeechFormatter.barcodeScannedNewSkuPrompt(), delayMs = 100L)
    }

    fun speakQuickArchiveSuccess(isExpOnly: Boolean) {
        speak(FeedbackSpeechFormatter.quickArchiveSuccessPrompt(isExpOnly), delayMs = 60L)
    }

    fun speakOcrDateDetected() {
        speak(FeedbackSpeechFormatter.ocrDateDetectedPrompt(), delayMs = 90L)
    }

    fun speakCommitSuccess(dateSpeechText: String) {
        speak("录入成功，${dateSpeechText}到期，合格", delayMs = 130L)
    }

    fun speakCommitTier(
        expirySpeechText: String,
        tier: ExpiryCalculator.ExpiryTier,
        daysRemaining: Long
    ) {
        val msg = FeedbackSpeechFormatter.commitTierPrompt(expirySpeechText, tier, daysRemaining)
        speak(msg, delayMs = 130L)
    }

    fun speakExpiredAlert() {
        speak(FeedbackSpeechFormatter.expiredInterceptPrompt(), delayMs = 150L)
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
        cancelScheduledSpeech()
        toneGenerator?.release()
        toneGenerator = null
        synchronized(ttsLock) {
            isTtsReady = false
            try {
                tts?.stop()
                tts?.shutdown()
            } catch (_: Throwable) {
            }
            tts = null
        }
    }
}
