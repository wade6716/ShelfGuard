package com.shelfguard.app.data.local.entity

import androidx.room.Embedded
import androidx.room.Relation

data class BatchWithProduct(
    @Embedded val batch: BatchEntity,
    @Relation(
        parentColumn = "barcode",
        entityColumn = "barcode"
    )
    val product: ProductEntity
)
