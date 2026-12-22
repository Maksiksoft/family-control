package ru.family.control.core.location

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface GeofenceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<GeofenceEntity>)

    @Query("SELECT * FROM geofences WHERE enabled = 1")
    suspend fun enabled(): List<GeofenceEntity>

    @Query("DELETE FROM geofences")
    suspend fun clear()

    @Query("SELECT * FROM geofences WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): GeofenceEntity?
}
