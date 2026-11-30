package com.shelfguard.app.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

        // 'Z' to '2', 'D' to '0'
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
        // Standard GB string should not be matched as date
        val gbNoise = "执行标准: GB/T 10781.1-2021"
        val parsedGb = ProductionDateParser.extractValidDate(gbNoise, referenceDate)
        assertNull(parsedGb)

        // Food production license number SC1...
        val scNoise = "许可证编号: SC10632011500123"
        val parsedSc = ProductionDateParser.extractValidDate(scNoise, referenceDate)
        assertNull(parsedSc)

        // Barcode
        val barcodeNoise = "6901234567890"
        val parsedBarcode = ProductionDateParser.extractValidDate(barcodeNoise, referenceDate)
        assertNull(parsedBarcode)

        // Mixed with real date: SC followed by production date
        val mixed = "SC10632011500123 2026.06.15 合格"
        val parsedMixed = ProductionDateParser.extractValidDate(mixed, referenceDate)
        assertEquals(LocalDate.of(2026, 6, 15), parsedMixed)
    }

    @Test
    fun testDateRangeValidation() {
        // Too far in past (> 5 years)
        val tooOld = ProductionDateParser.extractValidDate("2015.01.01", referenceDate)
        assertNull(tooOld)

        // Too far in future (> 3 years)
        val tooFuture = ProductionDateParser.extractValidDate("2035.01.01", referenceDate)
        assertNull(tooFuture)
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
    fun testExpiryAnchorVsProductionAnchorSemantics() {
        val expLines = listOf(
            "进口酸奶",
            "有效期至: 2027/05/01"
        )
        val expResult = ProductionDateParser.extractWithConfidence(expLines, expLines.joinToString("\n"), referenceDate)
        assertNotNull(expResult)
        assertEquals(LocalDate.of(2027, 5, 1), expResult?.date)
        assertEquals(true, expResult?.isHighConfidence)
        assertEquals(OcrDateType.EXPIRY, expResult?.dateType)

        // Future date mislabeled under production keyword should NOT be emitted as PRODUCTION
        val futureProdLines = listOf("生产日期: 2028/01/10")
        val rejected = ProductionDateParser.extractWithConfidence(futureProdLines, futureProdLines.joinToString("\n"), referenceDate)
        assertEquals(OcrDateType.UNKNOWN, rejected?.dateType ?: OcrDateType.UNKNOWN)
    }
}
