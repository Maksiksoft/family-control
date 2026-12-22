package ru.family.control.core.communications

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CommunicationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: CommunicationEntity)

    @Query("SELECT * FROM communication_events WHERE uploaded = 0 ORDER BY createdAtMillis DESC")
    fun pending(): Flow<List<CommunicationEntity>>

    @Query("UPDATE communication_events SET uploaded = 1 WHERE id = :id")
    suspend fun markUploaded(id: String)
}
