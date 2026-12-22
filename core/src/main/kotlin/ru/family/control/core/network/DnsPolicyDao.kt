package ru.family.control.core.network

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface DnsPolicyDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceAll(items: List<DnsPolicyEntity>)

    @Query("DELETE FROM dns_policies")
    suspend fun clear()

    @Query("SELECT * FROM dns_policies")
    suspend fun all(): List<DnsPolicyEntity>
}
