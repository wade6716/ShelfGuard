package com.shelfguard.app.data.remote

import com.google.gson.annotations.SerializedName
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit

/**
 * Network DTO matching Supabase `public.products` table schema.
 * Intentionally excludes local-only fields such as `image_path` and `sync_status`
 * so PostgREST never rejects upserts with unknown column errors.
 */
data class CloudProductDto(
    @SerializedName("store_id") val storeId: String,
    @SerializedName("barcode") val barcode: String,
    @SerializedName("name") val name: String,
    @SerializedName("spec") val spec: String = "",
    @SerializedName("category_zone") val categoryZone: String = "默认货架",
    @SerializedName("shelf_life_value") val shelfLifeValue: Int = 180,
    @SerializedName("shelf_life_unit") val shelfLifeUnit: String = ShelfLifeUnit.DAY.name,
    @SerializedName("warning_days_before") val warningDaysBefore: Int = 60,
    @SerializedName("discount_days_before") val discountDaysBefore: Int = 90,
    @SerializedName("updated_at") val updatedAt: Long = System.currentTimeMillis()
)

fun ProductEntity.toCloudDto(overrideStoreId: String? = null): CloudProductDto {
    return CloudProductDto(
        storeId = overrideStoreId ?: storeId,
        barcode = barcode,
        name = name,
        spec = spec,
        categoryZone = categoryZone,
        shelfLifeValue = shelfLifeValue,
        shelfLifeUnit = shelfLifeUnit.name,
        warningDaysBefore = warningDaysBefore,
        discountDaysBefore = discountDaysBefore,
        updatedAt = updatedAt
    )
}

fun CloudProductDto.toProductEntity(
    existingImagePath: String? = null,
    overrideStoreId: String? = null,
    syncStatus: Int = 0
): ProductEntity {
    val unit = try {
        ShelfLifeUnit.valueOf(shelfLifeUnit)
    } catch (_: Exception) {
        ShelfLifeUnit.DAY
    }
    return ProductEntity(
        barcode = barcode,
        name = name,
        spec = spec,
        categoryZone = categoryZone.ifBlank { "默认货架" },
        shelfLifeValue = shelfLifeValue,
        shelfLifeUnit = unit,
        warningDaysBefore = warningDaysBefore,
        discountDaysBefore = discountDaysBefore,
        updatedAt = updatedAt,
        imagePath = existingImagePath,
        storeId = overrideStoreId ?: storeId,
        syncStatus = syncStatus
    )
}
