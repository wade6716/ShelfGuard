package com.shelfguard.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {

    @Upsert
    suspend fun upsert(product: ProductEntity)

    @Upsert
    suspend fun upsertAll(products: List<ProductEntity>)

    @Query("SELECT * FROM products WHERE barcode = :barcode AND store_id = :storeId LIMIT 1")
    suspend fun getByBarcode(barcode: String, storeId: String): ProductEntity?

    @Query("SELECT * FROM products WHERE barcode = :barcode LIMIT 1")
    suspend fun getByBarcodeAnyStore(barcode: String): ProductEntity?

    @Query("SELECT * FROM products WHERE barcode = :barcode AND store_id = :storeId LIMIT 1")
    fun flowByBarcode(barcode: String, storeId: String): Flow<ProductEntity?>

    @Query("SELECT * FROM products WHERE store_id = :storeId ORDER BY updated_at DESC")
    fun getAllFlow(storeId: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE store_id = :storeId AND (name LIKE '%' || :query || '%' OR barcode LIKE '%' || :query || '%' OR category_zone LIKE '%' || :query || '%') ORDER BY updated_at DESC")
    fun searchProductsFlow(storeId: String, query: String): Flow<List<ProductEntity>>

    @Query("SELECT COUNT(*) FROM products WHERE store_id = :storeId")
    suspend fun count(storeId: String): Int

    @Query("SELECT COUNT(*) FROM products WHERE store_id = :storeId")
    fun countFlow(storeId: String): Flow<Int>

    @Query("SELECT * FROM products WHERE store_id = :storeId")
    suspend fun getAllSync(storeId: String): List<ProductEntity>

    @Query("SELECT * FROM products")
    suspend fun getAllAnyStoreSync(): List<ProductEntity>

    @Query("UPDATE products SET image_path = :imagePath, updated_at = :updatedAt WHERE barcode = :barcode")
    suspend fun updateImagePath(barcode: String, imagePath: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET name = :name, updated_at = :updatedAt, sync_status = 1 WHERE barcode = :barcode")
    suspend fun updateName(barcode: String, name: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET warning_days_before = :warningDays, discount_days_before = :discountDays, updated_at = :updatedAt, sync_status = 1 WHERE barcode = :barcode")
    suspend fun updateThresholds(barcode: String, warningDays: Int, discountDays: Int, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET category_zone = :categoryZone, shelf_life_value = :shelfLifeValue, shelf_life_unit = :shelfLifeUnit, warning_days_before = :warningDays, discount_days_before = :discountDays, updated_at = :updatedAt, sync_status = 1 WHERE barcode = :barcode")
    suspend fun updateShelfLifeAndZone(
        barcode: String,
        categoryZone: String,
        shelfLifeValue: Int,
        shelfLifeUnit: ShelfLifeUnit,
        warningDays: Int,
        discountDays: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE products SET store_id = :newStoreId, sync_status = 1 WHERE store_id = 'DEFAULT_STORE'")
    suspend fun migrateGuestProductsToStore(newStoreId: String)

    @Query("DELETE FROM products WHERE barcode = :barcode")
    suspend fun deleteByBarcode(barcode: String)

    @Query("DELETE FROM products WHERE barcode IN (:barcodes)")
    suspend fun deleteByBarcodes(barcodes: List<String>)
}
