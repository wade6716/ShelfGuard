package com.shelfguard.app.data.backup

import android.content.Context
import com.google.gson.Gson
import com.shelfguard.app.core.image.ImageStorageManager
import com.shelfguard.app.data.local.entity.BatchEntity
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.repository.ShelfRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class BackupManifest(
    val version: Int = 1,
    val appName: String = "ShelfGuard",
    val exportedAt: Long = System.currentTimeMillis(),
    val productCount: Int,
    val batchCount: Int,
    val imageCount: Int
)

data class BackupPayload(
    val products: List<ProductEntity>,
    val batches: List<BatchEntity>
)

data class BackupReport(
    val productCount: Int,
    val batchCount: Int,
    val imageCount: Int,
    val totalBytes: Long
)

data class RestoreReport(
    val restoredProductCount: Int,
    val restoredBatchCount: Int,
    val restoredImageCount: Int,
    val manifest: BackupManifest?
)

@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: ShelfRepository,
    private val imageStorageManager: ImageStorageManager,
    private val gson: Gson
) {

    /**
     * Exports full database (products & batches) and all compressed images into a single ZIP stream.
     */
    suspend fun exportBackupToStream(
        outputStream: OutputStream,
        onProgress: (String) -> Unit = {}
    ): BackupReport = withContext(Dispatchers.IO) {
        onProgress("正在读取商品与批次数据...")
        val products = repository.getAllProductsSync()
        val batches = repository.getAllBatchesSync()
        val imageFiles = imageStorageManager.getAllImageFiles()

        onProgress("正在压缩打包全量数据...")
        var writtenBytes = 0L

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zip ->
            // 1. Write manifest.json
            val manifest = BackupManifest(
                version = 1,
                appName = "ShelfGuard",
                exportedAt = System.currentTimeMillis(),
                productCount = products.size,
                batchCount = batches.size,
                imageCount = imageFiles.size
            )
            val manifestBytes = gson.toJson(manifest).toByteArray(Charsets.UTF_8)
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifestBytes)
            zip.closeEntry()
            writtenBytes += manifestBytes.size

            // 2. Write data.json
            val payload = BackupPayload(products = products, batches = batches)
            val payloadBytes = gson.toJson(payload).toByteArray(Charsets.UTF_8)
            zip.putNextEntry(ZipEntry("data.json"))
            zip.write(payloadBytes)
            zip.closeEntry()
            writtenBytes += payloadBytes.size

            // 3. Write images
            for ((index, file) in imageFiles.withIndex()) {
                if (index % 10 == 0 || index == imageFiles.size - 1) {
                    onProgress("正在打包图片 (${index + 1}/${imageFiles.size})...")
                }
                zip.putNextEntry(ZipEntry("images/${file.name}"))
                file.inputStream().use { input ->
                    val copied = input.copyTo(zip)
                    writtenBytes += copied
                }
                zip.closeEntry()
            }

            zip.finish()
            zip.flush()
        }

        onProgress("打包完成！")
        BackupReport(
            productCount = products.size,
            batchCount = batches.size,
            imageCount = imageFiles.size,
            totalBytes = writtenBytes
        )
    }

    /**
     * Restores full database and images from a given backup ZIP stream.
     */
    suspend fun restoreBackupFromStream(
        inputStream: InputStream,
        onProgress: (String) -> Unit = {}
    ): RestoreReport = withContext(Dispatchers.IO) {
        onProgress("正在解析备份数据包...")

        var manifest: BackupManifest? = null
        var payload: BackupPayload? = null
        var restoredImages = 0

        val targetImageDir = File(context.filesDir, "product_images").apply {
            if (!exists()) mkdirs()
        }

        ZipInputStream(BufferedInputStream(inputStream)).use { zip ->
            var entry: ZipEntry? = zip.nextEntry
            while (entry != null) {
                val entryName = entry.name
                when {
                    entryName == "manifest.json" -> {
                        val json = zip.bufferedReader(Charsets.UTF_8).readText()
                        manifest = try {
                            gson.fromJson(json, BackupManifest::class.java)
                        } catch (e: Exception) {
                            null
                        }
                    }
                    entryName == "data.json" -> {
                        val json = zip.bufferedReader(Charsets.UTF_8).readText()
                        payload = try {
                            gson.fromJson(json, BackupPayload::class.java)
                        } catch (e: Exception) {
                            null
                        }
                    }
                    entryName.startsWith("images/") && !entry.isDirectory -> {
                        val fileName = File(entryName).name
                        if (fileName.isNotBlank()) {
                            val destFile = File(targetImageDir, fileName)
                            FileOutputStream(destFile).use { out ->
                                zip.copyTo(out)
                                out.flush()
                            }
                            restoredImages++
                            if (restoredImages % 10 == 0) {
                                onProgress("正在还原实物照片 ($restoredImages)...")
                            }
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        onProgress("正在向本地数据库写入记录...")
        val restoredProducts = payload?.products ?: emptyList()
        val restoredBatches = payload?.batches ?: emptyList()

        if (restoredProducts.isNotEmpty() || restoredBatches.isNotEmpty()) {
            repository.importRestoredData(restoredProducts, restoredBatches)
        }

        onProgress("数据恢复完毕！")
        RestoreReport(
            restoredProductCount = restoredProducts.size,
            restoredBatchCount = restoredBatches.size,
            restoredImageCount = restoredImages,
            manifest = manifest
        )
    }
}
