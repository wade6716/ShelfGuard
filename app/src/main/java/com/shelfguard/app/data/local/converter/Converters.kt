package com.shelfguard.app.data.local.converter

import androidx.room.TypeConverter
import com.shelfguard.app.data.local.entity.BatchStatus
import com.shelfguard.app.data.local.entity.ShelfLifeUnit

class Converters {
    @TypeConverter
    fun fromShelfLifeUnit(value: ShelfLifeUnit): String = value.name

    @TypeConverter
    fun toShelfLifeUnit(value: String): ShelfLifeUnit = try {
        ShelfLifeUnit.valueOf(value)
    } catch (e: Exception) {
        ShelfLifeUnit.DAY
    }

    @TypeConverter
    fun fromBatchStatus(value: BatchStatus): String = value.name

    @TypeConverter
    fun toBatchStatus(value: String): BatchStatus = try {
        BatchStatus.valueOf(value)
    } catch (e: Exception) {
        BatchStatus.ACTIVE
    }
}
