package com.shelfguard.app.core.feedback

import com.shelfguard.app.core.util.ExpiryCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class FeedbackSpeechFormatterTest {

    @Test
    fun `buildPreferredChineseLocales prioritizes Chinese locales and deduplicates`() {
        val locales = FeedbackSpeechFormatter.buildPreferredChineseLocales(Locale.CHINA)
        assertEquals(Locale.SIMPLIFIED_CHINESE, locales.first())
        assertTrue(locales.contains(Locale.CHINESE))
        assertEquals(locales.distinct().size, locales.size)
    }

    @Test
    fun `isPendingSpeechValid enforces freshness window`() {
        assertFalse(FeedbackSpeechFormatter.isPendingSpeechValid(0L, 1000L))
        assertTrue(FeedbackSpeechFormatter.isPendingSpeechValid(1000L, 1500L))
        assertTrue(FeedbackSpeechFormatter.isPendingSpeechValid(1000L, 4000L))
        assertFalse(FeedbackSpeechFormatter.isPendingSpeechValid(1000L, 4001L))
        assertFalse(FeedbackSpeechFormatter.isPendingSpeechValid(2000L, 1000L))
    }

    @Test
    fun `option B action-guided prompts follow concise success-then-action format`() {
        assertEquals("扫码成功，请录入日期", FeedbackSpeechFormatter.barcodeScannedExistingPrompt(isExpOnly = false))
        assertEquals("扫码成功，请录入到期日", FeedbackSpeechFormatter.barcodeScannedExistingPrompt(isExpOnly = true))
        assertEquals("扫码成功，请选择保质期", FeedbackSpeechFormatter.barcodeScannedNewSkuPrompt())
        assertEquals("建档成功，请录入日期", FeedbackSpeechFormatter.quickArchiveSuccessPrompt(isExpOnly = false))
        assertEquals("建档成功，请录入到期日", FeedbackSpeechFormatter.quickArchiveSuccessPrompt(isExpOnly = true))
        assertEquals("识别成功，请确认日期", FeedbackSpeechFormatter.ocrDateDetectedPrompt())
        assertEquals("警报，已过期，请核对处理", FeedbackSpeechFormatter.expiredInterceptPrompt())
        assertEquals("语音提示已开启", FeedbackSpeechFormatter.voiceModeEnabledPrompt())
    }

    @Test
    fun `commitTierPrompt formats all expiry tiers cleanly`() {
        assertEquals(
            "录入成功，5月18日到期，合格",
            FeedbackSpeechFormatter.commitTierPrompt("5月18日", ExpiryCalculator.ExpiryTier.NORMAL, 40)
        )
        assertEquals(
            "录入成功，已入打折期，剩10天",
            FeedbackSpeechFormatter.commitTierPrompt("5月18日", ExpiryCalculator.ExpiryTier.YELLOW, 10)
        )
        assertEquals(
            "录入成功，注意临期，仅剩3天",
            FeedbackSpeechFormatter.commitTierPrompt("5月18日", ExpiryCalculator.ExpiryTier.ORANGE, 3)
        )
        assertEquals(
            "录入成功，警报，已过期",
            FeedbackSpeechFormatter.commitTierPrompt("5月18日", ExpiryCalculator.ExpiryTier.RED, -1)
        )
    }

    @Test
    fun `formatDateForSpeech omits year for current year and announces year for non-current year`() {
        val referenceDate = LocalDate.of(2026, 12, 2)

        assertEquals(
            "5月18日",
            FeedbackSpeechFormatter.formatDateForSpeech(LocalDate.of(2026, 5, 18), referenceDate)
        )
        assertEquals(
            "2027年5月18日",
            FeedbackSpeechFormatter.formatDateForSpeech(LocalDate.of(2027, 5, 18), referenceDate)
        )
        assertEquals(
            "2025年12月31日",
            FeedbackSpeechFormatter.formatDateForSpeech(LocalDate.of(2025, 12, 31), referenceDate)
        )
        assertEquals(
            "录入成功，2027年5月18日到期，合格",
            FeedbackSpeechFormatter.commitTierPrompt(
                expirySpeechText = FeedbackSpeechFormatter.formatDateForSpeech(
                    LocalDate.of(2027, 5, 18),
                    referenceDate
                ),
                tier = ExpiryCalculator.ExpiryTier.NORMAL,
                daysRemaining = 532
            )
        )
    }

    @Test
    fun `default speech rate is slightly faster than standard`() {
        assertEquals(1.2f, FeedbackSpeechFormatter.DEFAULT_SPEECH_RATE, 0.001f)
        assertTrue(FeedbackSpeechFormatter.DEFAULT_SPEECH_RATE > 1.0f)
    }
}
