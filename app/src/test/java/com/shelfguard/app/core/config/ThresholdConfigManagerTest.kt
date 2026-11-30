package com.shelfguard.app.core.config

import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class ThresholdConfigManagerTest {

    @Test
    fun testShelfLifeBracketMapping() {
        // 1 Year+
        assertEquals(ShelfLifeBracket.YEAR_PLUS, ShelfLifeBracket.fromShelfLife(1, ShelfLifeUnit.YEAR))
        assertEquals(ShelfLifeBracket.YEAR_PLUS, ShelfLifeBracket.fromShelfLife(2, ShelfLifeUnit.YEAR))
        assertEquals(ShelfLifeBracket.YEAR_PLUS, ShelfLifeBracket.fromShelfLife(12, ShelfLifeUnit.MONTH))
        assertEquals(ShelfLifeBracket.YEAR_PLUS, ShelfLifeBracket.fromShelfLife(365, ShelfLifeUnit.DAY))
        assertEquals(ShelfLifeBracket.YEAR_PLUS, ShelfLifeBracket.fromShelfLife(730, ShelfLifeUnit.DAY))

        // Half Year (180 ~ 364 days)
        assertEquals(ShelfLifeBracket.HALF_YEAR, ShelfLifeBracket.fromShelfLife(6, ShelfLifeUnit.MONTH))
        assertEquals(ShelfLifeBracket.HALF_YEAR, ShelfLifeBracket.fromShelfLife(180, ShelfLifeUnit.DAY))
        assertEquals(ShelfLifeBracket.HALF_YEAR, ShelfLifeBracket.fromShelfLife(240, ShelfLifeUnit.DAY))

        // Quarter Year (90 ~ 179 days)
        assertEquals(ShelfLifeBracket.QUARTER_YEAR, ShelfLifeBracket.fromShelfLife(3, ShelfLifeUnit.MONTH))
        assertEquals(ShelfLifeBracket.QUARTER_YEAR, ShelfLifeBracket.fromShelfLife(90, ShelfLifeUnit.DAY))
        assertEquals(ShelfLifeBracket.QUARTER_YEAR, ShelfLifeBracket.fromShelfLife(150, ShelfLifeUnit.DAY))

        // One Month (30 ~ 89 days)
        assertEquals(ShelfLifeBracket.ONE_MONTH, ShelfLifeBracket.fromShelfLife(1, ShelfLifeUnit.MONTH))
        assertEquals(ShelfLifeBracket.ONE_MONTH, ShelfLifeBracket.fromShelfLife(2, ShelfLifeUnit.MONTH))
        assertEquals(ShelfLifeBracket.ONE_MONTH, ShelfLifeBracket.fromShelfLife(30, ShelfLifeUnit.DAY))
        assertEquals(ShelfLifeBracket.ONE_MONTH, ShelfLifeBracket.fromShelfLife(60, ShelfLifeUnit.DAY))

        // Short Life (<30 days)
        assertEquals(ShelfLifeBracket.SHORT_LIFE, ShelfLifeBracket.fromShelfLife(29, ShelfLifeUnit.DAY))
        assertEquals(ShelfLifeBracket.SHORT_LIFE, ShelfLifeBracket.fromShelfLife(7, ShelfLifeUnit.DAY))
        assertEquals(ShelfLifeBracket.SHORT_LIFE, ShelfLifeBracket.fromShelfLife(1, ShelfLifeUnit.DAY))

        // EXP ONLY
        assertEquals(ShelfLifeBracket.EXP_ONLY, ShelfLifeBracket.fromShelfLife(0, ShelfLifeUnit.EXP_ONLY))
        assertEquals(ShelfLifeBracket.EXP_ONLY, ShelfLifeBracket.fromShelfLife(100, ShelfLifeUnit.EXP_ONLY))
    }

    @Test
    fun testDefaultThresholdsFor1YearProduct() {
        // User specific requirement: 保质期一年提前2个月预警 (60天)，提前3个月打折 (90天)
        val bracket = ShelfLifeBracket.fromShelfLife(1, ShelfLifeUnit.YEAR)
        assertEquals(ShelfLifeBracket.YEAR_PLUS, bracket)
        assertEquals(60, bracket.defaultWarningDays)
        assertEquals(90, bracket.defaultDiscountDays)
    }

    @Test
    fun testDefaultThresholdsForHalfYearProduct() {
        // User specific requirement: 大于6个月商品，默认提前60天预警 (60天)，提前90天打折 (90天)
        val bracket = ShelfLifeBracket.fromShelfLife(6, ShelfLifeUnit.MONTH)
        assertEquals(ShelfLifeBracket.HALF_YEAR, bracket)
        assertEquals(60, bracket.defaultWarningDays)
        assertEquals(90, bracket.defaultDiscountDays)
    }

    @Test
    fun testDefaultThresholdsForAllBrackets() {
        assertEquals(60, ShelfLifeBracket.YEAR_PLUS.defaultWarningDays)
        assertEquals(90, ShelfLifeBracket.YEAR_PLUS.defaultDiscountDays)

        assertEquals(60, ShelfLifeBracket.HALF_YEAR.defaultWarningDays)
        assertEquals(90, ShelfLifeBracket.HALF_YEAR.defaultDiscountDays)

        assertEquals(10, ShelfLifeBracket.QUARTER_YEAR.defaultWarningDays)
        assertEquals(15, ShelfLifeBracket.QUARTER_YEAR.defaultDiscountDays)

        assertEquals(5, ShelfLifeBracket.ONE_MONTH.defaultWarningDays)
        assertEquals(7, ShelfLifeBracket.ONE_MONTH.defaultDiscountDays)

        assertEquals(1, ShelfLifeBracket.SHORT_LIFE.defaultWarningDays)
        assertEquals(2, ShelfLifeBracket.SHORT_LIFE.defaultDiscountDays)

        assertEquals(3, ShelfLifeBracket.EXP_ONLY.defaultWarningDays)
        assertEquals(7, ShelfLifeBracket.EXP_ONLY.defaultDiscountDays)
    }
}
