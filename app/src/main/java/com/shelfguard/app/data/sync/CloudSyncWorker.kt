package com.shelfguard.app.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.shelfguard.app.core.auth.UserSessionManager
import com.shelfguard.app.core.config.SupabaseConfig
import com.shelfguard.app.data.local.AppDatabase
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.remote.CloudProductDto
import com.shelfguard.app.data.remote.CloudSyncApi
import com.shelfguard.app.data.remote.toCloudDto
import com.shelfguard.app.data.remote.toProductEntity
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

@HiltWorker
class CloudSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val database: AppDatabase,
    private val cloudSyncApi: CloudSyncApi,
    private val userSessionManager: UserSessionManager,
    private val gson: Gson
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val supabaseUrl = SupabaseConfig.DEFAULT_URL
        val supabaseKey = SupabaseConfig.DEFAULT_KEY
        val prefs = applicationContext.getSharedPreferences("shelfguard_sync", Context.MODE_PRIVATE)

        if (supabaseUrl.isBlank() || supabaseKey.isBlank()) {
            return Result.success()
        }

        val session = userSessionManager.getSession()
        if (!session.isLoggedIn || session.sessionToken.isBlank()) {
            // Guest / offline mode: never push local guest data to cloud
            return Result.success()
        }

        val currentStoreId = session.storeId
        val sessionToken = session.sessionToken
        val syncMutationDao = database.syncMutationDao()
        val productDao = database.productDao()

        var syncErrorMessage = ""

        // 1. Push Phase (batched upserts + deletes, skip dead-letter mutations >= 5 retries)
        val pendingMutations = syncMutationDao.getPendingMutations(maxRetry = 5, limit = 50)
        val upsertMutations = mutableListOf<Pair<Long, CloudProductDto>>()
        val deleteMutations = mutableListOf<Pair<Long, String>>()
        val completedIds = mutableListOf<Long>()

        for (mutation in pendingMutations) {
            when (mutation.entityType) {
                "PRODUCT" -> {
                    when (mutation.operation) {
                        "DELETE" -> {
                            val barcode = try {
                                gson.fromJson(mutation.payloadJson, JsonObject::class.java)
                                    ?.get("barcode")?.asString ?: mutation.entityId
                            } catch (_: Exception) {
                                mutation.entityId
                            }
                            deleteMutations.add(mutation.id to barcode)
                        }
                        else -> {
                            val dto = parseProductMutation(mutation.payloadJson, currentStoreId)
                            if (dto != null) {
                                upsertMutations.add(mutation.id to dto)
                            } else {
                                // Malformed payload; clear instead of blocking queue forever
                                completedIds.add(mutation.id)
                            }
                        }
                    }
                }
                else -> completedIds.add(mutation.id)
            }
        }

        if (upsertMutations.isNotEmpty()) {
            val pushRes = cloudSyncApi.pushProducts(
                supabaseUrl = supabaseUrl,
                supabaseKey = supabaseKey,
                sessionToken = sessionToken,
                products = upsertMutations.map { it.second }
            )
            if (pushRes.isSuccess) {
                completedIds.addAll(upsertMutations.map { it.first })
            } else {
                syncMutationDao.incrementRetryCounts(upsertMutations.map { it.first })
                syncErrorMessage = pushRes.exceptionOrNull()?.message ?: "上传商品字典失败"
            }
        }

        for ((mutationId, barcode) in deleteMutations) {
            val delRes = cloudSyncApi.deleteProduct(supabaseUrl, supabaseKey, sessionToken, barcode)
            if (delRes.isSuccess) {
                completedIds.add(mutationId)
            } else {
                syncMutationDao.incrementRetryCount(mutationId)
                if (syncErrorMessage.isEmpty()) {
                    syncErrorMessage = delRes.exceptionOrNull()?.message ?: "删除云端商品失败"
                }
            }
        }

        if (completedIds.isNotEmpty()) {
            syncMutationDao.deleteByIds(completedIds)
        }

        // 2. Pull Phase (store-scoped delta pull; preserve local image_path via safe @Upsert)
        val lastSyncKey = "last_sync_timestamp_$currentStoreId"
        val lastSyncTime = prefs.getLong(lastSyncKey, 0L)
        val pullRes = cloudSyncApi.pullProducts(supabaseUrl, supabaseKey, sessionToken, lastSyncTime)
        if (pullRes.isSuccess) {
            val cloudDtos = pullRes.getOrNull().orEmpty()
            if (cloudDtos.isNotEmpty()) {
                val mergedEntities = cloudDtos.map { dto ->
                    val existing = productDao.getByBarcodeAnyStore(dto.barcode)
                    dto.toProductEntity(
                        existingImagePath = existing?.imagePath,
                        overrideStoreId = currentStoreId,
                        syncStatus = 0
                    )
                }
                productDao.upsertAll(mergedEntities)
            }
            val maxUpdated = cloudDtos.maxOfOrNull { it.updatedAt } ?: lastSyncTime
            val nextSyncCursor = maxOf(lastSyncTime, maxUpdated)
            prefs.edit()
                .putLong(lastSyncKey, nextSyncCursor)
                .putLong("last_sync_success_time", System.currentTimeMillis())
                .putString("last_sync_error", syncErrorMessage)
                .apply()
        } else {
            val errMsg = pullRes.exceptionOrNull()?.message ?: "拉取门店字典失败"
            prefs.edit()
                .putString("last_sync_error", syncErrorMessage.ifEmpty { errMsg })
                .apply()
        }

        return Result.success()
    }

    private fun parseProductMutation(payloadJson: String, currentStoreId: String): CloudProductDto? {
        return try {
            val obj = gson.fromJson(payloadJson, JsonObject::class.java) ?: return null
            if (obj.has("shelfLifeValue")) {
                // Legacy camelCase ProductEntity JSON from earlier queue items
                val legacy = gson.fromJson(payloadJson, ProductEntity::class.java)
                val scopedStore = if (legacy.storeId.isBlank() || legacy.storeId == "DEFAULT_STORE") {
                    currentStoreId
                } else {
                    legacy.storeId
                }
                legacy.toCloudDto(overrideStoreId = scopedStore)
            } else {
                val dto = gson.fromJson(payloadJson, CloudProductDto::class.java)
                val scopedStore = if (dto.storeId.isBlank() || dto.storeId == "DEFAULT_STORE") {
                    currentStoreId
                } else {
                    dto.storeId
                }
                dto.copy(storeId = scopedStore)
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val WORK_NAME_PERIODIC = "shelfguard_periodic_cloud_sync"
        const val WORK_NAME_ONE_TIME = "shelfguard_onetime_cloud_sync"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<CloudSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun triggerImmediate(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME_ONE_TIME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
