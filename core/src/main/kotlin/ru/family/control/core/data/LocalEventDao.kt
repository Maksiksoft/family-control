package ru.family.control.core.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalEventDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: LocalEventEntity)

    @Query("SELECT * FROM local_events WHERE uploaded = 0 ORDER BY createdAtMillis DESC")
    fun pending(): Flow<List<LocalEventEntity>>

    @Query("UPDATE local_events SET uploaded = 1 WHERE id = :id")
    suspend fun markUploaded(id: String)
}
