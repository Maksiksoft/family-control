package ru.family.control.core.policy

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "app_policies")
data class AppPolicyEntity(
    @PrimaryKey val packageName: String,
    val mode: String,
    val dailyLimitMillis: Long,
    val extraMinutesAllowed: Int = 0,
    val updatedAtMillis: Long
)
