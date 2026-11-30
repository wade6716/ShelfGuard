package com.shelfguard.app.core.util

import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ProductionDateParserTest {

    private val referenceDate = LocalDate.of(2026, 11, 17)

    @Test
    fun testStandardFormatDates() {
        val parsedDot = ProductionDateParser.extractValidDate("生产日期 2026.05.18", referenceDate)
        assertEquals(LocalDate.of(2026, 5, 18), parsedDot)

        val parsedDash = ProductionDateParser.extractValidDate("EXP: 2025-12-30 合格", referenceDate)
        assertEquals(LocalDate.of(2025, 12, 30), parsedDash)

        val parsedSlash = ProductionDateParser.extractValidDate("2026/03/08 A区", referenceDate)
        assertEquals(LocalDate.of(2026, 3, 8), parsedSlash)

        val parsedChinese = ProductionDateParser.extractValidDate("2026年10月01日", referenceDate)
        assertEquals(LocalDate.of(2026, 10, 1), parsedChinese)
    }

    @Test
    fun testTwoDigitYear() {
        val parsedShort = ProductionDateParser.extractValidDate("PD: 26.04.12", referenceDate)
        assertEquals(LocalDate.of(2026, 4, 12), parsedShort)

        val parsedShort2 = ProductionDateParser.extractValidDate("25-11-20", referenceDate)
        assertEquals(LocalDate.of(2025, 11, 20), parsedShort2)
    }

    @Test
    fun testDotMatrixOcrConfusionNormalization() {
        // 'O' and 'o' to '0', 'l' and 'I' to '1'
        val rawOcr = "2O26.1l.I6"
        val parsed = ProductionDateParser.extractValidDate(rawOcr, referenceDate)
        assertEquals(LocalDate.of(2026, 11, 16), parsed)

        // 'S' to '5', 'B' to '8'
        val rawOcr2 = "202S/0B/20"
        val parsed2 = ProductionDateParser.extractValidDate(rawOcr2, referenceDate)
        assertEquals(LocalDate.of(2025, 8, 20), parsed2)

        // 'Z' to '2'
        val rawOcr3 = "Z0Z6.09.15"
        val parsed3 = ProductionDateParser.extractValidDate(rawOcr3, referenceDate)
        assertEquals(LocalDate.of(2026, 9, 15), parsed3)

        // Invalid month after de-confusion
        val rawInvalid = "2026.0D.15"
        assertNull(ProductionDateParser.extractValidDate(rawInvalid, referenceDate))
    }

    @Test
    fun testLeapYearDates() {
        val leapDate = ProductionDateParser.extractValidDate("2024.02.29", referenceDate)
        assertEquals(LocalDate.of(2024, 2, 29), leapDate)

        // Non leap year Feb 29
        val invalidLeap = ProductionDateParser.extractValidDate("2025.02.29", referenceDate)
        assertNull(invalidLeap)
    }

    @Test
    fun testExcludeNoisePatterns() {
        val gbNoise = "执行标准: GB/T 10781.1-2021"
        assertNull(ProductionDateParser.extractValidDate(gbNoise, referenceDate))

        val scNoise = "许可证编号: SC10632011500123"
        assertNull(ProductionDateParser.extractValidDate(scNoise, referenceDate))

        val barcodeNoise = "6901234567890"
        assertNull(ProductionDateParser.extractValidDate(barcodeNoise, referenceDate))

        val hotlineNoise = "客服电话: 400-800-2026"
        assertNull(ProductionDateParser.extractValidDate(hotlineNoise, referenceDate))

        val mixed = "SC10632011500123 2026.06.15 合格"
        assertEquals(LocalDate.of(2026, 6, 15), ProductionDateParser.extractValidDate(mixed, referenceDate))
    }

    @Test
    fun testDateRangeValidation() {
        assertNull(ProductionDateParser.extractValidDate("2015.01.01", referenceDate))
        assertNull(ProductionDateParser.extractValidDate("2035.01.01", referenceDate))
    }

    @Test
    fun testSemanticAnchorExtraction() {
        val ocrLines = listOf(
            "南京雨润食品有限公司",
            "执行标准: GB/T 20712",
            "生产日期: 2025/11/10",
            "保质期: 180天",
            "条码 6901234567890"
        )
        val result = ProductionDateParser.extractWithConfidence(ocrLines, ocrLines.joinToString("\n"), referenceDate)
        assertNotNull(result)
        assertEquals(LocalDate.of(2025, 11, 10), result?.date)
        assertEquals(true, result?.isHighConfidence)
        assertEquals(OcrDateType.PRODUCTION, result?.dateType)
    }

    @Test
    fun testExpiryAnchorAndFutureDateIronRule() {
        val expLines = listOf(
            "进口酸奶",
            "有效期至: 2027/05/01"
        )
        val expResult = ProductionDateParser.extractWithConfidence(expLines, expLines.joinToString("\n"), referenceDate)
        assertNotNull(expResult)
        assertEquals(LocalDate.of(2027, 5, 1), expResult?.date)
        assertEquals(true, expResult?.isHighConfidence)
        assertEquals(OcrDateType.EXPIRY, expResult?.dateType)

        // Future date even if mislabeled under production keyword MUST be classified as EXPIRY
        val futureProdLines = listOf("生产日期: 2028/01/10")
        val autoExpiry = ProductionDateParser.extractWithConfidence(futureProdLines, futureProdLines.joinToString("\n"), referenceDate)
        assertNotNull(autoExpiry)
        assertEquals(LocalDate.of(2028, 1, 10), autoExpiry?.date)
        assertEquals(OcrDateType.EXPIRY, autoExpiry?.dateType)

        // Unlabeled future date also auto-classified as EXPIRY with hint
        val unlabeledFuture = ProductionDateParser.extractWithConfidence(listOf("2027.08.15"), "2027.08.15", referenceDate)
        assertNotNull(unlabeledFuture)
        assertEquals(OcrDateType.EXPIRY, unlabeledFuture?.dateType)
        assertNotNull(unlabeledFuture?.reasonHint)
    }

    @Test
    fun testPlainNumericIsNotFalselyHighConfidence() {
        val plain = ProductionDateParser.extractWithConfidence(listOf("2026.05.18"), "2026.05.18", referenceDate)
        assertNotNull(plain)
        assertEquals(LocalDate.of(2026, 5, 18), plain?.date)
        assertFalse(plain!!.isHighConfidence)
        assertEquals(OcrDateType.UNKNOWN, plain.dateType)
    }

    @Test
    fun testDualDateExtractionAndPairing() {
        val lines = listOf("2026.03.01", "2026.09.01")
        val result = ProductionDateParser.extractWithConfidence(lines, lines.joinToString("\n"), referenceDate)
        assertNotNull(result)
        assertEquals(LocalDate.of(2026, 3, 1), result?.date)
        assertEquals(OcrDateType.PRODUCTION, result?.dateType)
        assertEquals(2, result?.alternativeCandidates?.size)
        assertEquals(LocalDate.of(2026, 9, 1), result?.alternativeCandidates?.get(1)?.date)
        assertEquals(OcrDateType.EXPIRY, result?.alternativeCandidates?.get(1)?.dateType)

        val inlineDual = ProductionDateParser.extractWithConfidence(
            listOf("PD 2026/05/01 EXP 2027/05/01"),
            "PD 2026/05/01 EXP 2027/05/01",
            referenceDate
        )
        assertNotNull(inlineDual)
        assertEquals(2, inlineDual?.alternativeCandidates?.size)
        assertEquals(OcrDateType.PRODUCTION, inlineDual?.alternativeCandidates?.get(0)?.dateType)
        assertEquals(OcrDateType.EXPIRY, inlineDual?.alternativeCandidates?.get(1)?.dateType)
    }

    @Test
    fun testCrossLineKeywordAndDotMatrixFormats() {
        val crossLine = ProductionDateParser.extractWithConfidence(
            listOf("有效期至", "2027.05.18"),
            "有效期至\n2027.05.18",
            referenceDate
        )
        assertEquals(LocalDate.of(2027, 5, 18), crossLine?.date)
        assertEquals(OcrDateType.EXPIRY, crossLine?.dateType)

        // Trailing shift/batch code & timestamps
        assertEquals(LocalDate.of(2026, 5, 18), ProductionDateParser.extractValidDate("20260518A1", referenceDate))
        assertEquals(LocalDate.of(2026, 5, 18), ProductionDateParser.extractValidDate("2026051801", referenceDate))
        assertEquals(LocalDate.of(2026, 5, 18), ProductionDateParser.extractValidDate("2026/05/18 14:20", referenceDate))

        // Split spaces & alternate separators & European format & standalone 6-digit
        assertEquals(LocalDate.of(2026, 5, 18), ProductionDateParser.extractValidDate("20 26.05.18", referenceDate))
        assertEquals(LocalDate.of(2026, 5, 18), ProductionDateParser.extractValidDate("2026·05·18", referenceDate))
        assertEquals(LocalDate.of(2026, 5, 18), ProductionDateParser.extractValidDate("2026:05:18", referenceDate))
        assertEquals(LocalDate.of(2027, 5, 18), ProductionDateParser.extractValidDate("18/05/2027", referenceDate))
        assertEquals(LocalDate.of(2026, 5, 18), ProductionDateParser.extractValidDate("260518", referenceDate))
    }

    @Test
    fun testResolveConfirmationDefaultsWithProductContext() {
        // Unlabeled future date -> defaults to expiry
        val futureRes = DateParseResult(LocalDate.of(2027, 6, 1), isHighConfidence = false, dateType = OcrDateType.EXPIRY)
        val futureDefaults = ProductionDateParser.resolveConfirmationDefaults(
            result = futureRes,
            shelfLifeUnit = ShelfLifeUnit.DAY,
            currentIsExpMode = false,
            referenceDate = referenceDate
        )
        assertTrue(futureDefaults.isExpiryDate)

        // Date strictly tomorrow (today + 1) with UNKNOWN type gets a helpful verification hint
        val tomorrowRes = DateParseResult(referenceDate.plusDays(1), false, OcrDateType.UNKNOWN)
        val tomorrowDefaults = ProductionDateParser.resolveConfirmationDefaults(
            result = tomorrowRes,
            shelfLifeUnit = ShelfLifeUnit.DAY,
            currentIsExpMode = false,
            referenceDate = referenceDate
        )
        assertNotNull(tomorrowDefaults.typeHint)

        // EXP_ONLY product always selects EXPIRY
        val expOnlyDefaults = ProductionDateParser.resolveConfirmationDefaults(
            result = DateParseResult(LocalDate.of(2026, 11, 20), false, OcrDateType.UNKNOWN),
            shelfLifeUnit = ShelfLifeUnit.EXP_ONLY,
            currentIsExpMode = false,
            referenceDate = referenceDate
        )
        assertTrue(expOnlyDefaults.isExpiryDate)
        assertNotNull(expOnlyDefaults.typeHint)
    }
}
