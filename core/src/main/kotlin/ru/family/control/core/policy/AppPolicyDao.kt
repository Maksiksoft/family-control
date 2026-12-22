package ru.family.control.core.policy

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AppPolicyDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<AppPolicyEntity>)

    @Query("SELECT * FROM app_policies")
    fun observeAll(): Flow<List<AppPolicyEntity>>

    @Query("SELECT * FROM app_policies WHERE packageName = :packageName LIMIT 1")
    suspend fun find(packageName: String): AppPolicyEntity?

    @Query("DELETE FROM app_policies")
    suspend fun clear()
}
