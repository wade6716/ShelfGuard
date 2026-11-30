package com.shelfguard.app.data.backup

import com.google.gson.Gson
import com.shelfguard.app.data.local.entity.BatchEntity
import com.shelfguard.app.data.local.entity.BatchStatus
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val gson = Gson()

    @Test
    fun testBackupZipStructureAndSerialization() {
        val products = listOf(
            ProductEntity(
                barcode = "6901234567890",
                name = "测试纯牛奶",
                spec = "250ml",
                categoryZone = "乳品冷饮",
                shelfLifeValue = 180,
                shelfLifeUnit = ShelfLifeUnit.DAY,
                warningDaysBefore = 20,
                discountDaysBefore = 30,
                imagePath = "product_images/6901234567890.webp"
            )
        )

        val batches = listOf(
            BatchEntity(
                batchId = "test_batch_1",
                barcode = "6901234567890",
                productionDate = "2026-05-01",
                expiryDate = "2026-11-01",
                warningTriggerDate = "2026-10-12",
                discountTriggerDate = "2026-10-02",
                status = BatchStatus.ACTIVE
            )
        )

        val manifest = BackupManifest(
            version = 1,
            appName = "ShelfGuard",
            exportedAt = System.currentTimeMillis(),
            productCount = products.size,
            batchCount = batches.size,
            imageCount = 1
        )

        val payload = BackupPayload(products = products, batches = batches)

        // Write to in-memory ZIP
        val byteOut = ByteArrayOutputStream()
        ZipOutputStream(byteOut).use { zip ->
            // 1. manifest
            val mBytes = gson.toJson(manifest).toByteArray(Charsets.UTF_8)
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(mBytes)
            zip.closeEntry()

            // 2. data
            val dBytes = gson.toJson(payload).toByteArray(Charsets.UTF_8)
            zip.putNextEntry(ZipEntry("data.json"))
            zip.write(dBytes)
            zip.closeEntry()

            // 3. fake image
            zip.putNextEntry(ZipEntry("images/6901234567890.webp"))
            zip.write(byteArrayOf(1, 2, 3, 4, 5))
            zip.closeEntry()
        }

        // Read and verify ZIP
        val zipBytes = byteOut.toByteArray()
        assertTrue(zipBytes.isNotEmpty())

        var readManifest: BackupManifest? = null
        var readPayload: BackupPayload? = null
        var imageEntryFound = false

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zipIn ->
            var entry = zipIn.nextEntry
            while (entry != null) {
                when (entry.name) {
                    "manifest.json" -> {
                        val json = zipIn.bufferedReader(Charsets.UTF_8).readText()
                        readManifest = gson.fromJson(json, BackupManifest::class.java)
                    }
                    "data.json" -> {
                        val json = zipIn.bufferedReader(Charsets.UTF_8).readText()
                        readPayload = gson.fromJson(json, BackupPayload::class.java)
                    }
                    "images/6901234567890.webp" -> {
                        imageEntryFound = true
                    }
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }

        assertNotNull(readManifest)
        assertEquals(1, readManifest?.productCount)
        assertEquals(1, readManifest?.batchCount)
        assertEquals(1, readManifest?.imageCount)

        assertNotNull(readPayload)
        assertEquals("6901234567890", readPayload?.products?.first()?.barcode)
        assertEquals("product_images/6901234567890.webp", readPayload?.products?.first()?.imagePath)
        assertEquals("test_batch_1", readPayload?.batches?.first()?.batchId)
        assertTrue(imageEntryFound)
    }
}
