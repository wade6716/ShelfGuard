package com.shelfguard.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.shelfguard.app.data.local.entity.SyncMutationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncMutationDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(mutation: SyncMutationEntity): Long

    @Query("SELECT * FROM sync_mutations WHERE retry_count < :maxRetry ORDER BY id ASC LIMIT :limit")
    suspend fun getPendingMutations(maxRetry: Int = 5, limit: Int = 50): List<SyncMutationEntity>

    @Query("DELETE FROM sync_mutations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM sync_mutations WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("UPDATE sync_mutations SET retry_count = retry_count + 1 WHERE id = :id")
    suspend fun incrementRetryCount(id: Long)

    @Query("UPDATE sync_mutations SET retry_count = retry_count + 1 WHERE id IN (:ids)")
    suspend fun incrementRetryCounts(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM sync_mutations WHERE retry_count < :maxRetry")
    fun getPendingCountFlow(maxRetry: Int = 5): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_mutations WHERE retry_count >= :maxRetry")
    fun getFailedCountFlow(maxRetry: Int = 5): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_mutations WHERE retry_count < :maxRetry")
    suspend fun getPendingCount(maxRetry: Int = 5): Int

    @Query("UPDATE sync_mutations SET retry_count = 0 WHERE retry_count >= 5")
    suspend fun resetFailedMutations()

    @Query("DELETE FROM sync_mutations WHERE retry_count >= 5")
    suspend fun clearFailedMutations()
}
