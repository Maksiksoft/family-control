package ru.family.control.core.location

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationPointDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(point: LocationPointEntity)

    @Query("SELECT * FROM location_history WHERE deviceId = :deviceId ORDER BY recordedAtMillis DESC LIMIT :limit")
    fun history(deviceId: String, limit: Int = 500): Flow<List<LocationPointEntity>>

    @Query("SELECT * FROM location_history WHERE uploaded = 0 ORDER BY recordedAtMillis DESC")
    fun pending(): Flow<List<LocationPointEntity>>

    @Query("UPDATE location_history SET uploaded = 1 WHERE id = :id")
    suspend fun markUploaded(id: String)
}
