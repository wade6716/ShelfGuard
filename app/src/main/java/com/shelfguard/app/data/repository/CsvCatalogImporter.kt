package com.shelfguard.app.data.repository

import androidx.room.withTransaction
import com.google.gson.Gson
import com.shelfguard.app.core.auth.UserSessionManager
import com.shelfguard.app.core.config.ThresholdConfigManager
import com.shelfguard.app.data.local.AppDatabase
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import com.shelfguard.app.data.local.entity.SyncMutationEntity
import com.shelfguard.app.data.remote.toCloudDto
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CsvCatalogImporter @Inject constructor(
    private val database: AppDatabase,
    private val gson: Gson = Gson(),
    private val userSessionManager: UserSessionManager,
    private val thresholdConfigManager: ThresholdConfigManager
) {
    data class ImportResult(
        val totalCount: Int,
        val successCount: Int,
        val failedCount: Int
    )

    companion object {
        /**
         * Decodes CSV bytes using strict UTF-8 (stripping UTF-8 BOM), falling back to GBK/GB18030
         * commonly produced by Chinese retail POS / Excel exports.
         */
        fun decodeCsvBytes(bytes: ByteArray): String {
            val cleanBytes = if (bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte()
            ) {
                bytes.copyOfRange(3, bytes.size)
            } else {
                bytes
            }

            return try {
                val decoder = Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                decoder.decode(ByteBuffer.wrap(cleanBytes)).toString()
            } catch (_: Exception) {
                try {
                    String(cleanBytes, Charset.forName("GBK"))
                } catch (_: Exception) {
                    String(cleanBytes, Charsets.UTF_8)
                }
            }
        }
    }

    suspend fun importFromCsv(inputStream: InputStream): ImportResult {
        val rawBytes = inputStream.readBytes()
        if (rawBytes.isEmpty()) return ImportResult(0, 0, 0)

        val text = decodeCsvBytes(rawBytes)
        val lines = text.lineSequence().toList()
        if (lines.isEmpty()) return ImportResult(0, 0, 0)

        val currentStoreId = userSessionManager.getStoreId()
        val products = mutableListOf<ProductEntity>()
        val mutations = mutableListOf<SyncMutationEntity>()
        var success = 0
        var failed = 0

        val startIndex = if (lines[0].contains("barcode", ignoreCase = true) || lines[0].contains("条码")) 1 else 0

        for (i in startIndex until lines.size) {
            val line = lines[i].trim()
            if (line.isBlank()) continue

            val tokens = line.split(",").map { it.trim().removeSurrounding("\"") }
            if (tokens.size < 2 || tokens[0].isBlank() || tokens[1].isBlank()) {
                failed++
                continue
            }

            try {
                val barcode = tokens[0]
                val name = tokens[1]
                val spec = if (tokens.size > 2) tokens[2] else ""
                val categoryZone = if (tokens.size > 3 && tokens[3].isNotBlank()) tokens[3] else "默认货架"
                val shelfLifeDays = if (tokens.size > 4) tokens[4].toIntOrNull() ?: 180 else 180

                val thresholds = thresholdConfigManager.getThresholdsForProduct(shelfLifeDays, ShelfLifeUnit.DAY)
                val existingImage = database.productDao().getByBarcodeAnyStore(barcode)?.imagePath

                val product = ProductEntity(
                    barcode = barcode,
                    name = name,
                    spec = spec,
                    categoryZone = categoryZone,
                    shelfLifeValue = shelfLifeDays,
                    shelfLifeUnit = ShelfLifeUnit.DAY,
                    warningDaysBefore = thresholds.warningDaysBefore,
                    discountDaysBefore = thresholds.discountDaysBefore,
                    imagePath = existingImage,
                    storeId = currentStoreId,
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = 1
                )
                products.add(product)
                mutations.add(
                    SyncMutationEntity(
                        entityType = "PRODUCT",
                        entityId = product.barcode,
                        operation = "UPSERT",
                        payloadJson = gson.toJson(product.toCloudDto())
                    )
                )
                success++
            } catch (_: Exception) {
                failed++
            }
        }

        if (products.isNotEmpty()) {
            database.withTransaction {
                val productDao = database.productDao()
                val syncMutationDao = database.syncMutationDao()
                productDao.upsertAll(products)
                mutations.forEach { syncMutationDao.insert(it) }
            }
        }

        return ImportResult(
            totalCount = lines.size - startIndex,
            successCount = success,
            failedCount = failed
        )
    }
}
