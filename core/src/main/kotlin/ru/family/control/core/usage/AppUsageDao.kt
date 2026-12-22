package ru.family.control.core.usage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AppUsageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceAll(items: List<AppUsageEntity>)

    @Query("SELECT * FROM app_usage WHERE deviceId = :deviceId AND dayMillis = :dayMillis ORDER BY foregroundMillis DESC")
    fun forDay(deviceId: String, dayMillis: Long): Flow<List<AppUsageEntity>>
}
