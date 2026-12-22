package ru.family.control.core.network

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DnsDomainDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: DnsDomainEntity)

    @Query("SELECT * FROM dns_domains WHERE uploaded = 0 ORDER BY recordedAtMillis DESC")
    fun pending(): Flow<List<DnsDomainEntity>>

    @Query("UPDATE dns_domains SET uploaded = 1 WHERE id = :id")
    suspend fun markUploaded(id: String)

    @Query("SELECT * FROM dns_domains WHERE deviceId = :deviceId ORDER BY recordedAtMillis DESC LIMIT :limit")
    fun history(deviceId: String, limit: Int = 500): Flow<List<DnsDomainEntity>>
}
