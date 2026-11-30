package com.shelfguard.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class CsvEncodingTest {

    @Test
    fun testUtf8WithBomDecoding() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val content = "条码,品名,规格,货架,保质期\n6901234567890,蒙牛纯牛奶,250ml,乳品冷柜,180"
        val decoded = CsvCatalogImporter.decodeCsvBytes(bom + content.toByteArray(Charsets.UTF_8))
        assertTrue(decoded.startsWith("条码,品名"))
        assertTrue(decoded.contains("蒙牛纯牛奶"))
    }

    @Test
    fun testGbkCsvFallbackDecoding() {
        val content = "条码,品名,规格,货架,保质期\n6901234567890,伊利安慕希,205g,乳品冷柜,180"
        val gbkBytes = content.toByteArray(Charset.forName("GBK"))
        val decoded = CsvCatalogImporter.decodeCsvBytes(gbkBytes)
        assertEquals(content, decoded)
    }
}
