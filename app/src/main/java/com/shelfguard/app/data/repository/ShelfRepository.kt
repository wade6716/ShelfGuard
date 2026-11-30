package com.shelfguard.app.data.repository

import androidx.room.withTransaction
import com.google.gson.Gson
import com.shelfguard.app.core.auth.UserSessionManager
import com.shelfguard.app.core.config.ThresholdConfigManager
import com.shelfguard.app.data.local.AppDatabase
import com.shelfguard.app.data.local.entity.BatchEntity
import com.shelfguard.app.data.local.entity.BatchStatus
import com.shelfguard.app.data.local.entity.BatchWithProduct
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import com.shelfguard.app.data.local.entity.SyncMutationEntity
import com.shelfguard.app.data.remote.toCloudDto
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class BatchCommitResult(
    val savedBatch: BatchEntity,
    val previousBatch: BatchEntity?,
    val wasMerged: Boolean
)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ShelfRepository @Inject constructor(
    private val database: AppDatabase,
    private val gson: Gson = Gson(),
    private val userSessionManager: UserSessionManager
) {
    private val productDao = database.productDao()
    private val batchDao = database.batchDao()
    private val syncMutationDao = database.syncMutationDao()

    private val sessionFlow = userSessionManager.sessionFlow

    fun getProductFlow(barcode: String): Flow<ProductEntity?> = sessionFlow.flatMapLatest { session ->
        productDao.flowByBarcode(barcode, session.storeId)
    }

    suspend fun getProduct(barcode: String): ProductEntity? {
        val storeId = userSessionManager.getStoreId()
        return productDao.getByBarcode(barcode, storeId)
    }

    fun getAllProductsFlow(): Flow<List<ProductEntity>> = sessionFlow.flatMapLatest { session ->
        productDao.getAllFlow(session.storeId)
    }

    fun searchProductsFlow(query: String): Flow<List<ProductEntity>> = sessionFlow.flatMapLatest { session ->
        productDao.searchProductsFlow(session.storeId, query)
    }

    fun getActiveBatchesForBarcode(barcode: String): Flow<List<BatchEntity>> = sessionFlow.flatMapLatest { session ->
        batchDao.getActiveBatchesForBarcode(session.storeId, session.userId, barcode)
    }

    suspend fun getActiveBatchesForBarcodeSync(barcode: String): List<BatchEntity> {
        val session = userSessionManager.getSession()
        return batchDao.getOpenBatchesForBarcodeSync(session.storeId, session.userId, barcode)
    }

    fun getRedBatches(todayIso: String): Flow<List<BatchWithProduct>> = sessionFlow.flatMapLatest { session ->
        batchDao.getRedTierBatches(session.storeId, session.userId, todayIso)
    }

    fun getOrangeBatches(todayIso: String): Flow<List<BatchWithProduct>> = sessionFlow.flatMapLatest { session ->
        batchDao.getOrangeTierBatches(session.storeId, session.userId, todayIso)
    }

    fun getYellowBatches(todayIso: String): Flow<List<BatchWithProduct>> = sessionFlow.flatMapLatest { session ->
        batchDao.getYellowTierBatches(session.storeId, session.userId, todayIso)
    }

    fun getDiscountedOnShelfBatches(todayIso: String): Flow<List<BatchWithProduct>> = sessionFlow.flatMapLatest { session ->
        batchDao.getDiscountedOnShelfBatches(session.storeId, session.userId, todayIso)
    }

    fun getRedCount(todayIso: String): Flow<Int> = sessionFlow.flatMapLatest { session ->
        batchDao.getRedTierCount(session.storeId, session.userId, todayIso)
    }

    fun getOrangeCount(todayIso: String): Flow<Int> = sessionFlow.flatMapLatest { session ->
        batchDao.getOrangeTierCount(session.storeId, session.userId, todayIso)
    }

    fun getYellowCount(todayIso: String): Flow<Int> = sessionFlow.flatMapLatest { session ->
        batchDao.getYellowTierCount(session.storeId, session.userId, todayIso)
    }

    fun getTodayHandledBatchesFlow(startOfDayMillis: Long): Flow<List<BatchWithProduct>> = sessionFlow.flatMapLatest { session ->
        batchDao.getTodayHandledBatches(session.storeId, session.userId, startOfDayMillis)
    }

    fun getPendingMutationsCountFlow(): Flow<Int> = syncMutationDao.getPendingCountFlow()

    fun getFailedMutationsCountFlow(): Flow<Int> = syncMutationDao.getFailedCountFlow()

    suspend fun retryFailedMutations() {
        syncMutationDao.resetFailedMutations()
    }

    suspend fun clearFailedMutations() {
        syncMutationDao.clearFailedMutations()
    }

    fun getAllBatchesWithProductFlow(): Flow<List<BatchWithProduct>> = sessionFlow.flatMapLatest { session ->
        batchDao.getAllBatchesWithProductFlow(session.storeId, session.userId)
    }

    fun getAllBatchesForBarcodeFlow(barcode: String): Flow<List<BatchWithProduct>> = sessionFlow.flatMapLatest { session ->
        batchDao.getAllBatchesForBarcodeFlow(session.storeId, session.userId, barcode)
    }

    suspend fun upsertProductWithOutbox(
        product: ProductEntity,
        recalculateBatches: Boolean = true
    ) = database.withTransaction {
        val existing = productDao.getByBarcodeAnyStore(product.barcode)
        val finalImagePath = product.imagePath ?: existing?.imagePath
        val storeId = if (product.storeId.isNotBlank() && product.storeId != "DEFAULT_STORE") {
            product.storeId
        } else {
            userSessionManager.getStoreId()
        }
        val updatedProduct = product.copy(
            imagePath = finalImagePath,
            storeId = storeId,
            updatedAt = System.currentTimeMillis(),
            syncStatus = 1
        )
        productDao.upsert(updatedProduct)

        if (recalculateBatches) {
            val openBatches = batchDao.getOpenBatchesForBarcodeAnyUserSync(product.barcode)
            for (batch in openBatches) {
                val expDate = try {
                    LocalDate.parse(batch.expiryDate)
                } catch (_: Exception) {
                    null
                }
                if (expDate != null) {
                    val warningTrigger = expDate.minusDays(updatedProduct.warningDaysBefore.toLong()).toString()
                    val discountTrigger = expDate.minusDays(updatedProduct.discountDaysBefore.toLong()).toString()
                    batchDao.updateBatchTriggers(batch.batchId, warningTrigger, discountTrigger)
                }
            }
        }

        enqueueProductUpsertMutation(updatedProduct)
    }

    suspend fun updateProductShelfLifeAndZone(
        barcode: String,
        categoryZone: String,
        shelfLifeValue: Int,
        shelfLifeUnit: ShelfLifeUnit,
        thresholdConfigManager: ThresholdConfigManager
    ): ProductEntity? = database.withTransaction {
        val storeId = userSessionManager.getStoreId()
        val existing = productDao.getByBarcode(barcode, storeId) ?: return@withTransaction null
        val thresholds = thresholdConfigManager.getThresholdsForProduct(shelfLifeValue, shelfLifeUnit)
        val updated = existing.copy(
            categoryZone = categoryZone.ifBlank { "默认货架" },
            shelfLifeValue = shelfLifeValue,
            shelfLifeUnit = shelfLifeUnit,
            warningDaysBefore = thresholds.warningDaysBefore,
            discountDaysBefore = thresholds.discountDaysBefore,
            updatedAt = System.currentTimeMillis(),
            syncStatus = 1
        )
        productDao.upsert(updated)

        val openBatches = batchDao.getOpenBatchesForBarcodeAnyUserSync(barcode)
        for (batch in openBatches) {
            val baseDate = if (shelfLifeUnit == ShelfLifeUnit.EXP_ONLY) {
                try { LocalDate.parse(batch.expiryDate) } catch (_: Exception) { null }
            } else {
                batch.productionDate?.let {
                    try { LocalDate.parse(it) } catch (_: Exception) { null }
                }
            }
            if (baseDate != null) {
                val newExpiry = com.shelfguard.app.core.util.ExpiryCalculator.calculateExpiryDate(
                    baseDate,
                    shelfLifeValue,
                    shelfLifeUnit
                )
                val (warn, disc) = com.shelfguard.app.core.util.ExpiryCalculator.calculateTriggerDates(
                    newExpiry,
                    thresholds.warningDaysBefore,
                    thresholds.discountDaysBefore
                )
                batchDao.updateBatchDates(
                    batchId = batch.batchId,
                    productionDate = if (shelfLifeUnit == ShelfLifeUnit.EXP_ONLY) null else baseDate.toString(),
                    expiryDate = newExpiry.toString(),
                    warningTriggerDate = warn.toString(),
                    discountTriggerDate = disc.toString()
                )
            } else {
                val expDate = try { LocalDate.parse(batch.expiryDate) } catch (_: Exception) { null }
                if (expDate != null) {
                    val (warn, disc) = com.shelfguard.app.core.util.ExpiryCalculator.calculateTriggerDates(
                        expDate,
                        thresholds.warningDaysBefore,
                        thresholds.discountDaysBefore
                    )
                    batchDao.updateBatchTriggers(batch.batchId, warn.toString(), disc.toString())
                }
            }
        }

        enqueueProductUpsertMutation(updated)
        updated
    }

    suspend fun updateProductThresholdsAndRecalculateBatches(
        barcode: String,
        warningDaysBefore: Int,
        discountDaysBefore: Int
    ) = database.withTransaction {
        productDao.updateThresholds(barcode, warningDaysBefore, discountDaysBefore)
        val openBatches = batchDao.getOpenBatchesForBarcodeAnyUserSync(barcode)
        for (batch in openBatches) {
            val expDate = try {
                LocalDate.parse(batch.expiryDate)
            } catch (_: Exception) {
                null
            }
            if (expDate != null) {
                val warningTrigger = expDate.minusDays(warningDaysBefore.toLong()).toString()
                val discountTrigger = expDate.minusDays(discountDaysBefore.toLong()).toString()
                batchDao.updateBatchTriggers(batch.batchId, warningTrigger, discountTrigger)
            }
        }
        val updatedProduct = productDao.getByBarcodeAnyStore(barcode)
        if (updatedProduct != null) {
            enqueueProductUpsertMutation(updatedProduct)
        }
    }

    suspend fun applyThresholdRulesToAllProducts(
        thresholdConfigManager: ThresholdConfigManager
    ) = database.withTransaction {
        val storeId = userSessionManager.getStoreId()
        val allProducts = productDao.getAllSync(storeId)
        for (prod in allProducts) {
            val thresholds = thresholdConfigManager.getThresholdsForProduct(prod.shelfLifeValue, prod.shelfLifeUnit)
            if (prod.warningDaysBefore != thresholds.warningDaysBefore || prod.discountDaysBefore != thresholds.discountDaysBefore) {
                productDao.updateThresholds(prod.barcode, thresholds.warningDaysBefore, thresholds.discountDaysBefore)
                val openBatches = batchDao.getOpenBatchesForBarcodeAnyUserSync(prod.barcode)
                for (batch in openBatches) {
                    val expDate = try {
                        LocalDate.parse(batch.expiryDate)
                    } catch (_: Exception) {
                        null
                    }
                    if (expDate != null) {
                        val warningTrigger = expDate.minusDays(thresholds.warningDaysBefore.toLong()).toString()
                        val discountTrigger = expDate.minusDays(thresholds.discountDaysBefore.toLong()).toString()
                        batchDao.updateBatchTriggers(batch.batchId, warningTrigger, discountTrigger)
                    }
                }
                val updatedProd = prod.copy(
                    warningDaysBefore = thresholds.warningDaysBefore,
                    discountDaysBefore = thresholds.discountDaysBefore,
                    updatedAt = System.currentTimeMillis()
                )
                enqueueProductUpsertMutation(updatedProd)
            }
        }
    }

    suspend fun updateProductName(barcode: String, name: String) = database.withTransaction {
        productDao.updateName(barcode, name)
        val existing = productDao.getByBarcodeAnyStore(barcode)
        if (existing != null) {
            enqueueProductUpsertMutation(existing)
        }
    }

    suspend fun deleteProductWithOutbox(barcode: String) = database.withTransaction {
        val storeId = userSessionManager.getStoreId()
        productDao.deleteByBarcode(barcode)
        batchDao.deleteByBarcode(barcode)
        syncMutationDao.insert(
            SyncMutationEntity(
                entityType = "PRODUCT",
                entityId = barcode,
                operation = "DELETE",
                payloadJson = gson.toJson(mapOf("store_id" to storeId, "barcode" to barcode))
            )
        )
    }

    suspend fun deleteProductsWithOutbox(barcodes: List<String>) = database.withTransaction {
        if (barcodes.isEmpty()) return@withTransaction
        val storeId = userSessionManager.getStoreId()
        productDao.deleteByBarcodes(barcodes)
        batchDao.deleteByBarcodes(barcodes)
        for (barcode in barcodes) {
            syncMutationDao.insert(
                SyncMutationEntity(
                    entityType = "PRODUCT",
                    entityId = barcode,
                    operation = "DELETE",
                    payloadJson = gson.toJson(mapOf("store_id" to storeId, "barcode" to barcode))
                )
            )
        }
    }

    suspend fun recordBatchWithOutbox(
        barcode: String,
        productionDate: String?,
        expiryDate: String,
        warningTriggerDate: String,
        discountTriggerDate: String,
        shelfNote: String = ""
    ): BatchCommitResult = database.withTransaction {
        val currentStoreId = userSessionManager.getStoreId()
        val currentUserId = userSessionManager.getUserId()
        val existingOpen = batchDao.findOpenBatch(currentStoreId, currentUserId, barcode, expiryDate)

        val batchToSave = if (existingOpen != null) {
            existingOpen.copy(
                productionDate = productionDate ?: existingOpen.productionDate,
                warningTriggerDate = warningTriggerDate,
                discountTriggerDate = discountTriggerDate,
                shelfNote = shelfNote.ifBlank { existingOpen.shelfNote },
                syncStatus = 1
            )
        } else {
            BatchEntity(
                batchId = UUID.randomUUID().toString(),
                barcode = barcode,
                productionDate = productionDate,
                expiryDate = expiryDate,
                warningTriggerDate = warningTriggerDate,
                discountTriggerDate = discountTriggerDate,
                status = BatchStatus.ACTIVE,
                createdAt = System.currentTimeMillis(),
                storeId = currentStoreId,
                userId = currentUserId,
                shelfNote = shelfNote,
                syncStatus = 1
            )
        }

        batchDao.upsert(batchToSave)
        BatchCommitResult(
            savedBatch = batchToSave,
            previousBatch = existingOpen,
            wasMerged = existingOpen != null
        )
    }

    suspend fun rollbackBatchCommit(result: BatchCommitResult) = database.withTransaction {
        if (result.previousBatch != null) {
            batchDao.upsert(result.previousBatch)
        } else {
            batchDao.deleteBatch(result.savedBatch.batchId)
        }
    }

    suspend fun updateBatchStatusWithOutbox(
        batchId: String,
        status: BatchStatus
    ) = database.withTransaction {
        val handledAt = if (status == BatchStatus.ACTIVE) null else System.currentTimeMillis()
        batchDao.updateBatchStatus(
            batchId = batchId,
            status = status,
            handledAt = handledAt ?: 0L,
            syncStatus = 1
        )
        if (handledAt == null) {
            val batch = batchDao.getBatchById(batchId)
            if (batch != null) {
                batchDao.upsert(batch.copy(status = BatchStatus.ACTIVE, handledAt = null, syncStatus = 1))
            }
        }
    }

    suspend fun updateBatchesStatusBulk(
        batchIds: List<String>,
        status: BatchStatus
    ) = database.withTransaction {
        if (batchIds.isEmpty()) return@withTransaction
        val handledAt = System.currentTimeMillis()
        batchDao.updateBatchesStatus(
            batchIds = batchIds,
            status = status,
            handledAt = handledAt,
            syncStatus = 1
        )
    }

    suspend fun updateBatchShelfNote(batchId: String, shelfNote: String) = database.withTransaction {
        batchDao.updateBatchShelfNote(batchId, shelfNote.trim())
    }

    suspend fun undoBatch(batchId: String) = database.withTransaction {
        batchDao.deleteBatch(batchId)
    }

    suspend fun deleteBatch(batchId: String) = database.withTransaction {
        batchDao.deleteBatch(batchId)
    }

    suspend fun updateBatchDates(
        batchId: String,
        productionDate: String?,
        expiryDate: String,
        warningTriggerDate: String,
        discountTriggerDate: String
    ) = database.withTransaction {
        val target = batchDao.getBatchById(batchId) ?: return@withTransaction
        val duplicate = batchDao.findOtherOpenBatch(
            storeId = target.storeId,
            userId = target.userId,
            barcode = target.barcode,
            expiryDate = expiryDate,
            excludeBatchId = batchId
        )
        if (duplicate != null) {
            batchDao.updateBatchDates(
                batchId = duplicate.batchId,
                productionDate = productionDate ?: duplicate.productionDate,
                expiryDate = expiryDate,
                warningTriggerDate = warningTriggerDate,
                discountTriggerDate = discountTriggerDate
            )
            batchDao.deleteBatch(batchId)
        } else {
            batchDao.updateBatchDates(
                batchId = batchId,
                productionDate = productionDate,
                expiryDate = expiryDate,
                warningTriggerDate = warningTriggerDate,
                discountTriggerDate = discountTriggerDate
            )
        }
    }

    fun getRecentBatchesWithProductFlow(limit: Int = 5): Flow<List<BatchWithProduct>> = sessionFlow.flatMapLatest { session ->
        batchDao.getRecentBatchesWithProductFlow(session.storeId, session.userId, limit)
    }

    fun getTodayCommittedCountFlow(startOfDayMillis: Long): Flow<Int> = sessionFlow.flatMapLatest { session ->
        batchDao.getTodayCommittedCountFlow(session.storeId, session.userId, startOfDayMillis)
    }

    /**
     * Updates local-only product image path without triggering cascade deletes
     * and without enqueueing a cloud mutation (images are strictly local-only).
     */
    suspend fun updateProductImage(barcode: String, imagePath: String) = database.withTransaction {
        productDao.updateImagePath(barcode, imagePath)
    }

    suspend fun cleanupArchivedBatches(daysOld: Int = 90): Int = database.withTransaction {
        val session = userSessionManager.getSession()
        val cutoffMillis = System.currentTimeMillis() - daysOld * 24L * 60L * 60L * 1000L
        batchDao.deleteArchivedOlderThan(session.storeId, session.userId, cutoffMillis)
    }

    suspend fun migrateGuestDataToCurrentSession() = database.withTransaction {
        val session = userSessionManager.getSession()
        if (!session.isLoggedIn || session.storeId == "DEFAULT_STORE") return@withTransaction

        val guestProducts = productDao.getAllSync("DEFAULT_STORE")
        productDao.migrateGuestProductsToStore(session.storeId)
        batchDao.migrateGuestBatchesToSession(session.storeId, session.userId)

        for (prod in guestProducts) {
            enqueueProductUpsertMutation(prod.copy(storeId = session.storeId))
        }
    }

    suspend fun getAllProductsSync(): List<ProductEntity> =
        productDao.getAllSync(userSessionManager.getStoreId())

    suspend fun getAllBatchesSync(): List<BatchEntity> {
        val session = userSessionManager.getSession()
        return batchDao.getAllBatchesSync(session.storeId, session.userId)
    }

    fun getProductCountFlow(): Flow<Int> = sessionFlow.flatMapLatest { session ->
        productDao.countFlow(session.storeId)
    }

    fun getBatchCountFlow(): Flow<Int> = sessionFlow.flatMapLatest { session ->
        batchDao.countAllFlow(session.storeId, session.userId)
    }

    suspend fun importRestoredData(
        products: List<ProductEntity>,
        batches: List<BatchEntity>
    ) = database.withTransaction {
        val currentStoreId = userSessionManager.getStoreId()
        val currentUserId = userSessionManager.getUserId()
        if (products.isNotEmpty()) {
            val scopedProducts = products.map { p ->
                val existing = productDao.getByBarcodeAnyStore(p.barcode)
                p.copy(
                    storeId = currentStoreId,
                    imagePath = p.imagePath ?: existing?.imagePath
                )
            }
            productDao.upsertAll(scopedProducts)
        }
        if (batches.isNotEmpty()) {
            val scopedBatches = batches.map { b ->
                b.copy(storeId = currentStoreId, userId = currentUserId)
            }
            batchDao.upsertAll(scopedBatches)
        }
    }

    private suspend fun enqueueProductUpsertMutation(product: ProductEntity) {
        syncMutationDao.insert(
            SyncMutationEntity(
                entityType = "PRODUCT",
                entityId = product.barcode,
                operation = "UPSERT",
                payloadJson = gson.toJson(product.toCloudDto())
            )
        )
    }
}
