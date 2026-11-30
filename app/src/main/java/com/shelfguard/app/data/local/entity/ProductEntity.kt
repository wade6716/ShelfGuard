package com.shelfguard.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.google.gson.annotations.SerializedName

enum class ShelfLifeUnit { DAY, MONTH, YEAR, EXP_ONLY }

@Entity(
    tableName = "products",
    indices = [
        Index(value = ["store_id"])
    ]
)
data class ProductEntity(
    @PrimaryKey
    @ColumnInfo(name = "barcode")
    @SerializedName("barcode")
    val barcode: String,

    @ColumnInfo(name = "name")
    @SerializedName("name")
    val name: String,

    @ColumnInfo(name = "spec")
    @SerializedName("spec")
    val spec: String = "",

    @ColumnInfo(name = "category_zone")
    @SerializedName("category_zone")
    val categoryZone: String = "默认货架",

    @ColumnInfo(name = "shelf_life_value")
    @SerializedName("shelf_life_value")
    val shelfLifeValue: Int, // e.g., 6 (Months) or 180 (Days)

    @ColumnInfo(name = "shelf_life_unit")
    @SerializedName("shelf_life_unit")
    val shelfLifeUnit: ShelfLifeUnit,

    @ColumnInfo(name = "warning_days_before")
    @SerializedName("warning_days_before")
    val warningDaysBefore: Int, // Red/Orange threshold

    @ColumnInfo(name = "discount_days_before")
    @SerializedName("discount_days_before")
    val discountDaysBefore: Int, // Yellow threshold

    @ColumnInfo(name = "updated_at")
    @SerializedName("updated_at")
    val updatedAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "image_path")
    @SerializedName("image_path")
    val imagePath: String? = null,

    @ColumnInfo(name = "store_id")
    @SerializedName("store_id")
    val storeId: String = "DEFAULT_STORE",

    @ColumnInfo(name = "sync_status")
    @SerializedName("sync_status")
    val syncStatus: Int = 1 // 0 = Synced, 1 = Dirty/Pending
)
