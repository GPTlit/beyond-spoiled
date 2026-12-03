package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AddonDao {
    @Query("SELECT * FROM stremio_addons ORDER BY orderIndex ASC, installedAt ASC")
    fun getAllAddons(): Flow<List<AddonEntity>>

    @Query("SELECT * FROM stremio_addons ORDER BY orderIndex ASC, installedAt ASC")
    suspend fun getAllAddonsSync(): List<AddonEntity>

    @Query("SELECT * FROM stremio_addons WHERE id = :id LIMIT 1")
    suspend fun getAddon(id: String): AddonEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(addon: AddonEntity)

    @Query("DELETE FROM stremio_addons WHERE id = :id")
    suspend fun deleteAddon(id: String)

    @Query("UPDATE stremio_addons SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE stremio_addons SET orderIndex = :orderIndex WHERE id = :id")
    suspend fun updateOrder(id: String, orderIndex: Int)

    @Query("UPDATE stremio_addons SET lastSyncedAt = :syncedAt, lastError = :error WHERE id = :id")
    suspend fun updateSyncStatus(id: String, syncedAt: Long, error: String?)

    @Query("SELECT COUNT(*) FROM stremio_addons")
    suspend fun count(): Int
}
