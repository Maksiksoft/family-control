package ru.family.control.core.location

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "location_history")
data class LocationPointEntity(
    @PrimaryKey val id: String,
    val deviceId: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val batteryPercent: Int,
    val recordedAtMillis: Long,
    val uploaded: Boolean = false
)
