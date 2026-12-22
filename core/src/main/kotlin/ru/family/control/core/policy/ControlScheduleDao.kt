package ru.family.control.core.policy

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ControlScheduleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ControlScheduleEntity>)

    @Query("SELECT * FROM control_schedules WHERE enabled = 1")
    suspend fun enabled(): List<ControlScheduleEntity>

    @Query("DELETE FROM control_schedules")
    suspend fun clear()
}
