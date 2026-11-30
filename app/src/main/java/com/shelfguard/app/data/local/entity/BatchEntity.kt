package com.shelfguard.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.google.gson.annotations.SerializedName

enum class BatchStatus { ACTIVE, DISCOUNTED, REMOVED, SOLD_OUT }

@Entity(
    tableName = "inventory_batches",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["barcode"],
            childColumns = ["barcode"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["barcode"]),
        Index(value = ["store_id", "user_id", "barcode", "expiry_date"]),
        Index(value = ["store_id", "user_id", "status", "warning_trigger_date", "expiry_date"])
    ]
)
data class BatchEntity(
    @PrimaryKey
    @ColumnInfo(name = "batch_id")
    @SerializedName("batch_id")
    val batchId: String, // UUID

    @ColumnInfo(name = "barcode")
    @SerializedName("barcode")
    val barcode: String,

    @ColumnInfo(name = "production_date")
    @SerializedName("production_date")
    val productionDate: String?, // ISO YYYY-MM-DD

    @ColumnInfo(name = "expiry_date")
    @SerializedName("expiry_date")
    val expiryDate: String, // ISO YYYY-MM-DD

    @ColumnInfo(name = "warning_trigger_date")
    @SerializedName("warning_trigger_date")
    val warningTriggerDate: String, // ISO YYYY-MM-DD

    @ColumnInfo(name = "discount_trigger_date")
    @SerializedName("discount_trigger_date")
    val discountTriggerDate: String, // ISO YYYY-MM-DD

    @ColumnInfo(name = "status")
    @SerializedName("status")
    val status: BatchStatus = BatchStatus.ACTIVE,

    @ColumnInfo(name = "created_at")
    @SerializedName("created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "handled_at")
    @SerializedName("handled_at")
    val handledAt: Long? = null,

    @ColumnInfo(name = "store_id")
    @SerializedName("store_id")
    val storeId: String = "DEFAULT_STORE",

    @ColumnInfo(name = "user_id")
    @SerializedName("user_id")
    val userId: String = "DEFAULT_USER",

    @ColumnInfo(name = "shelf_note")
    @SerializedName("shelf_note")
    val shelfNote: String = "",

    @ColumnInfo(name = "sync_status")
    @SerializedName("sync_status")
    val syncStatus: Int = 1
)
