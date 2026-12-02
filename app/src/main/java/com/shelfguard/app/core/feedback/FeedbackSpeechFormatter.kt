package com.shelfguard.app.core.feedback

import com.shelfguard.app.core.util.ExpiryCalculator
import java.time.LocalDate
import java.util.Locale

enum class TtsEngineStatus {
    INITIALIZING,
    READY,
    UNAVAILABLE
}

/**
 * Pure formatting and locale/retry helpers for TTS voice feedback.
 */
object FeedbackSpeechFormatter {

    const val DEFAULT_SPEECH_RATE = 1.2f

    fun buildPreferredChineseLocales(defaultLocale: Locale = Locale.getDefault()): List<Locale> {
        return listOf(
            Locale.SIMPLIFIED_CHINESE,
            Locale.CHINA,
            Locale.CHINESE,
            Locale.forLanguageTag("zh-CN"),
            defaultLocale
        ).distinct()
    }

    fun isPendingSpeechValid(
        queuedAtMs: Long,
        nowMs: Long,
        maxAgeMs: Long = 3000L
    ): Boolean {
        return queuedAtMs > 0L && (nowMs - queuedAtMs) in 0L..maxAgeMs
    }

    fun barcodeScannedExistingPrompt(isExpOnly: Boolean): String {
        return if (isExpOnly) "扫码成功，请录入到期日" else "扫码成功，请录入日期"
    }

    fun barcodeScannedNewSkuPrompt(): String = "扫码成功，请选择保质期"

    fun quickArchiveSuccessPrompt(isExpOnly: Boolean): String {
        return if (isExpOnly) "建档成功，请录入到期日" else "建档成功，请录入日期"
    }

    fun ocrDateDetectedPrompt(): String = "识别成功，请确认日期"

    fun formatDateForSpeech(
        date: LocalDate,
        referenceDate: LocalDate = LocalDate.now()
    ): String {
        return if (date.year != referenceDate.year) {
            "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
        } else {
            "${date.monthValue}月${date.dayOfMonth}日"
        }
    }

    fun commitTierPrompt(
        expirySpeechText: String,
        tier: ExpiryCalculator.ExpiryTier,
        daysRemaining: Long
    ): String {
        return when (tier) {
            ExpiryCalculator.ExpiryTier.NORMAL -> "录入成功，${expirySpeechText}到期，合格"
            ExpiryCalculator.ExpiryTier.YELLOW -> "录入成功，已入打折期，剩${daysRemaining}天"
            ExpiryCalculator.ExpiryTier.ORANGE -> "录入成功，注意临期，仅剩${daysRemaining}天"
            ExpiryCalculator.ExpiryTier.RED -> "录入成功，警报，已过期"
        }
    }

    fun expiredInterceptPrompt(): String = "警报，已过期，请核对处理"

    fun voiceModeEnabledPrompt(): String = "语音提示已开启"
}
