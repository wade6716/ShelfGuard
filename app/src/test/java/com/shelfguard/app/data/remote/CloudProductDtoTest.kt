package com.shelfguard.app.data.remote

import com.google.gson.Gson
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CloudProductDtoTest {

    private val gson = Gson()

    @Test
    fun testCloudDtoExcludesLocalImagePathAndSyncStatus() {
        val entity = ProductEntity(
            barcode = "6901234567890",
            name = "蒙牛纯牛奶",
            spec = "250ml",
            categoryZone = "乳品冷柜",
            shelfLifeValue = 6,
            shelfLifeUnit = ShelfLifeUnit.MONTH,
            warningDaysBefore = 60,
            discountDaysBefore = 90,
            imagePath = "product_images/6901234567890.webp",
            storeId = "STORE_01",
            syncStatus = 1
        )

        val dto = entity.toCloudDto()
        val json = gson.toJson(dto)

        assertFalse(json.contains("image_path"))
        assertFalse(json.contains("sync_status"))
        assertEquals("STORE_01", dto.storeId)
        assertEquals("MONTH", dto.shelfLifeUnit)

        val roundTrip = dto.toProductEntity(existingImagePath = "product_images/6901234567890.webp", syncStatus = 0)
        assertEquals("product_images/6901234567890.webp", roundTrip.imagePath)
        assertEquals(ShelfLifeUnit.MONTH, roundTrip.shelfLifeUnit)
        assertEquals(0, roundTrip.syncStatus)
    }
}
