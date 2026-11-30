package com.shelfguard.app.core.config

import android.content.Context
import com.shelfguard.app.core.util.ExpiryCalculator
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

enum class ShelfLifeBracket(
    val label: String,
    val description: String,
    val defaultWarningDays: Int,
    val defaultDiscountDays: Int
) {
    YEAR_PLUS(
        label = "保质期 1 年及以上",
        description = "如白酒、调味品、罐头 (≥365天)",
        defaultWarningDays = 60, // 提前2个月预警 (满足用户典型诉求)
        defaultDiscountDays = 90 // 提前3个月打折
    ),
    HALF_YEAR(
        label = "保质期 半年~1 年",
        description = "如饼干、常温奶、食用油 (180~359天)",
        defaultWarningDays = 60, // 大于6个月商品：默认提前60天预警 (2个月)
        defaultDiscountDays = 90 // 默认提前90天打折 (3个月)
    ),
    QUARTER_YEAR(
        label = "保质期 3~6 个月",
        description = "如风味发酵乳、膨化食品 (90~179天)",
        defaultWarningDays = 10,
        defaultDiscountDays = 15
    ),
    ONE_MONTH(
        label = "保质期 1~3 个月",
        description = "如冷藏饮料、预包装熟食 (30~89天)",
        defaultWarningDays = 5,
        defaultDiscountDays = 7
    ),
    SHORT_LIFE(
        label = "短保 1 个月以内",
        description = "如鲜奶、现烤面包、生鲜便当 (<30天)",
        defaultWarningDays = 1,
        defaultDiscountDays = 2
    ),
    EXP_ONLY(
        label = "仅录到期日 (EXP)",
        description = "未标生产日期的进口品与散装点心",
        defaultWarningDays = 3,
        defaultDiscountDays = 7
    );

    companion object {
        fun fromShelfLife(value: Int, unit: ShelfLifeUnit): ShelfLifeBracket {
            if (unit == ShelfLifeUnit.EXP_ONLY) return EXP_ONLY
            if (unit == ShelfLifeUnit.YEAR && value >= 1) return YEAR_PLUS
            if (unit == ShelfLifeUnit.MONTH && value >= 12) return YEAR_PLUS
            val days = ExpiryCalculator.approximateDays(value, unit)
            return when {
                days >= 360 -> YEAR_PLUS
                days >= 180 -> HALF_YEAR
                days >= 90  -> QUARTER_YEAR
                days >= 30  -> ONE_MONTH
                else        -> SHORT_LIFE
            }
        }
    }
}

@Singleton
class ThresholdConfigManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs = context.getSharedPreferences("shelfguard_threshold_rules", Context.MODE_PRIVATE)

    fun getThresholds(bracket: ShelfLifeBracket): ExpiryCalculator.WarningThresholds {
        val warningKey = "warn_${bracket.name}"
        val discountKey = "disc_${bracket.name}"
        val warn = prefs.getInt(warningKey, bracket.defaultWarningDays)
        val disc = prefs.getInt(discountKey, bracket.defaultDiscountDays)
        return ExpiryCalculator.WarningThresholds(warningDaysBefore = warn, discountDaysBefore = disc)
    }

    fun getThresholdsForProduct(shelfLifeValue: Int, shelfLifeUnit: ShelfLifeUnit): ExpiryCalculator.WarningThresholds {
        val bracket = ShelfLifeBracket.fromShelfLife(shelfLifeValue, shelfLifeUnit)
        return getThresholds(bracket)
    }

    fun getAllThresholds(): Map<ShelfLifeBracket, ExpiryCalculator.WarningThresholds> {
        return ShelfLifeBracket.values().associateWith { getThresholds(it) }
    }

    fun saveThresholds(bracket: ShelfLifeBracket, warningDays: Int, discountDays: Int) {
        prefs.edit()
            .putInt("warn_${bracket.name}", warningDays.coerceAtLeast(0))
            .putInt("disc_${bracket.name}", discountDays.coerceAtLeast(0))
            .apply()
    }

    fun saveAllThresholds(thresholds: Map<ShelfLifeBracket, ExpiryCalculator.WarningThresholds>) {
        val editor = prefs.edit()
        thresholds.forEach { (bracket, t) ->
            editor.putInt("warn_${bracket.name}", t.warningDaysBefore.coerceAtLeast(0))
            editor.putInt("disc_${bracket.name}", t.discountDaysBefore.coerceAtLeast(0))
        }
        editor.apply()
    }

    fun resetToDefaults() {
        prefs.edit().clear().apply()
    }
}
