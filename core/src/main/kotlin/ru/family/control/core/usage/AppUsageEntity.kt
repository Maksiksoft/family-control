package ru.family.control.core.usage

import androidx.room.Entity

@Entity(tableName = "app_usage", primaryKeys = ["deviceId", "packageName", "dayMillis"])
data class AppUsageEntity(
    val deviceId: String,
    val packageName: String,
    val dayMillis: Long,
    val foregroundMillis: Long,
    val launchCount: Int,
    val updatedAtMillis: Long
)
