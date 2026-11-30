package com.shelfguard.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sync_mutations")
data class SyncMutationEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "entity_type") val entityType: String,   // "PRODUCT" or "BATCH"
    @ColumnInfo(name = "entity_id") val entityId: String,       // barcode or batch_id
    @ColumnInfo(name = "operation") val operation: String,      // "UPSERT" or "STATUS_CHANGE"
    @ColumnInfo(name = "payload_json") val payloadJson: String, // Serialized JSON
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "retry_count") val retryCount: Int = 0
)
