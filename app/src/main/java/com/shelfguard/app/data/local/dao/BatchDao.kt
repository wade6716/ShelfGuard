package com.shelfguard.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.shelfguard.app.data.local.entity.BatchEntity
import com.shelfguard.app.data.local.entity.BatchStatus
import com.shelfguard.app.data.local.entity.BatchWithProduct
import kotlinx.coroutines.flow.Flow

@Dao
interface BatchDao {

    @Upsert
    suspend fun upsert(batch: BatchEntity)

    @Upsert
    suspend fun upsertAll(batches: List<BatchEntity>)

    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND barcode = :barcode AND expiry_date = :expiryDate AND status IN ('ACTIVE', 'DISCOUNTED') LIMIT 1")
    suspend fun findOpenBatch(storeId: String, userId: String, barcode: String, expiryDate: String): BatchEntity?

    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND barcode = :barcode AND expiry_date = :expiryDate AND batch_id != :excludeBatchId AND status IN ('ACTIVE', 'DISCOUNTED') LIMIT 1")
    suspend fun findOtherOpenBatch(
        storeId: String,
        userId: String,
        barcode: String,
        expiryDate: String,
        excludeBatchId: String
    ): BatchEntity?

    @Query("SELECT * FROM inventory_batches WHERE batch_id = :batchId LIMIT 1")
    suspend fun getBatchById(batchId: String): BatchEntity?

    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND barcode = :barcode AND status IN ('ACTIVE', 'DISCOUNTED') ORDER BY expiry_date ASC")
    fun getActiveBatchesForBarcode(storeId: String, userId: String, barcode: String): Flow<List<BatchEntity>>

    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND barcode = :barcode AND status IN ('ACTIVE', 'DISCOUNTED') ORDER BY expiry_date ASC")
    suspend fun getOpenBatchesForBarcodeSync(storeId: String, userId: String, barcode: String): List<BatchEntity>

    @Query("SELECT * FROM inventory_batches WHERE barcode = :barcode AND status IN ('ACTIVE', 'DISCOUNTED') ORDER BY expiry_date ASC")
    suspend fun getOpenBatchesForBarcodeAnyUserSync(barcode: String): List<BatchEntity>

    @Query("UPDATE inventory_batches SET status = :status, handled_at = :handledAt, sync_status = :syncStatus WHERE batch_id = :batchId")
    suspend fun updateBatchStatus(
        batchId: String,
        status: BatchStatus,
        handledAt: Long = System.currentTimeMillis(),
        syncStatus: Int = 1
    )

    @Query("UPDATE inventory_batches SET status = :status, handled_at = :handledAt, sync_status = :syncStatus WHERE batch_id IN (:batchIds)")
    suspend fun updateBatchesStatus(
        batchIds: List<String>,
        status: BatchStatus,
        handledAt: Long = System.currentTimeMillis(),
        syncStatus: Int = 1
    )

    @Query("UPDATE inventory_batches SET shelf_note = :shelfNote, sync_status = 1 WHERE batch_id = :batchId")
    suspend fun updateBatchShelfNote(batchId: String, shelfNote: String)

    // Food-Safety critical: Both ACTIVE and DISCOUNTED batches on shelf must appear in RED and ORANGE when warning/expiry arrives!
    @Transaction
    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND status IN ('ACTIVE', 'DISCOUNTED') AND expiry_date <= :todayIso ORDER BY expiry_date ASC")
    fun getRedTierBatches(storeId: String, userId: String, todayIso: String): Flow<List<BatchWithProduct>>

    @Transaction
    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND status IN ('ACTIVE', 'DISCOUNTED') AND expiry_date > :todayIso AND warning_trigger_date <= :todayIso ORDER BY expiry_date ASC")
    fun getOrangeTierBatches(storeId: String, userId: String, todayIso: String): Flow<List<BatchWithProduct>>

    @Transaction
    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND status = 'ACTIVE' AND warning_trigger_date > :todayIso AND discount_trigger_date <= :todayIso ORDER BY expiry_date ASC")
    fun getYellowTierBatches(storeId: String, userId: String, todayIso: String): Flow<List<BatchWithProduct>>

    @Transaction
    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND status = 'DISCOUNTED' AND warning_trigger_date > :todayIso ORDER BY expiry_date ASC")
    fun getDiscountedOnShelfBatches(storeId: String, userId: String, todayIso: String): Flow<List<BatchWithProduct>>

    @Query("SELECT COUNT(*) FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND status IN ('ACTIVE', 'DISCOUNTED') AND expiry_date <= :todayIso")
    fun getRedTierCount(storeId: String, userId: String, todayIso: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND status IN ('ACTIVE', 'DISCOUNTED') AND expiry_date > :todayIso AND warning_trigger_date <= :todayIso")
    fun getOrangeTierCount(storeId: String, userId: String, todayIso: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND status = 'ACTIVE' AND warning_trigger_date > :todayIso AND discount_trigger_date <= :todayIso")
    fun getYellowTierCount(storeId: String, userId: String, todayIso: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND status IN ('ACTIVE', 'DISCOUNTED') AND warning_trigger_date <= :todayIso")
    suspend fun getRedAndOrangeCountSync(storeId: String, userId: String, todayIso: String): Int

    @Transaction
    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND handled_at >= :startOfDayMillis ORDER BY handled_at DESC")
    fun getTodayHandledBatches(storeId: String, userId: String, startOfDayMillis: Long): Flow<List<BatchWithProduct>>

    @Query("DELETE FROM inventory_batches WHERE batch_id = :batchId")
    suspend fun deleteBatch(batchId: String)

    @Query("DELETE FROM inventory_batches WHERE barcode = :barcode")
    suspend fun deleteByBarcode(barcode: String)

    @Query("DELETE FROM inventory_batches WHERE barcode IN (:barcodes)")
    suspend fun deleteByBarcodes(barcodes: List<String>)

    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId")
    suspend fun getAllBatchesSync(storeId: String, userId: String): List<BatchEntity>

    @Query("SELECT * FROM inventory_batches")
    suspend fun getAllBatchesAnyUserSync(): List<BatchEntity>

    @Query("SELECT COUNT(*) FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId")
    suspend fun countAll(storeId: String, userId: String): Int

    @Query("SELECT COUNT(*) FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId")
    fun countAllFlow(storeId: String, userId: String): Flow<Int>

    @Transaction
    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId ORDER BY created_at DESC")
    fun getAllBatchesWithProductFlow(storeId: String, userId: String): Flow<List<BatchWithProduct>>

    @Transaction
    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND barcode = :barcode ORDER BY expiry_date ASC")
    fun getAllBatchesForBarcodeFlow(storeId: String, userId: String, barcode: String): Flow<List<BatchWithProduct>>

    @Query("UPDATE inventory_batches SET warning_trigger_date = :warningTriggerDate, discount_trigger_date = :discountTriggerDate, sync_status = 1 WHERE batch_id = :batchId")
    suspend fun updateBatchTriggers(batchId: String, warningTriggerDate: String, discountTriggerDate: String)

    @Transaction
    @Query("SELECT * FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId ORDER BY created_at DESC LIMIT :limit")
    fun getRecentBatchesWithProductFlow(storeId: String, userId: String, limit: Int = 5): Flow<List<BatchWithProduct>>

    @Query("SELECT COUNT(*) FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND created_at >= :startOfDayMillis")
    fun getTodayCommittedCountFlow(storeId: String, userId: String, startOfDayMillis: Long): Flow<Int>

    @Query("UPDATE inventory_batches SET production_date = :productionDate, expiry_date = :expiryDate, warning_trigger_date = :warningTriggerDate, discount_trigger_date = :discountTriggerDate, sync_status = 1 WHERE batch_id = :batchId")
    suspend fun updateBatchDates(
        batchId: String,
        productionDate: String?,
        expiryDate: String,
        warningTriggerDate: String,
        discountTriggerDate: String
    )

    @Query("DELETE FROM inventory_batches WHERE store_id = :storeId AND user_id = :userId AND status IN ('REMOVED', 'SOLD_OUT') AND COALESCE(handled_at, created_at) < :cutoffMillis")
    suspend fun deleteArchivedOlderThan(storeId: String, userId: String, cutoffMillis: Long): Int

    @Query("UPDATE inventory_batches SET store_id = :newStoreId, user_id = :newUserId WHERE store_id = 'DEFAULT_STORE'")
    suspend fun migrateGuestBatchesToSession(newStoreId: String, newUserId: String)
}
