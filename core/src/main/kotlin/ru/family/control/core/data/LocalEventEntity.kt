package ru.family.control.core.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "local_events")
data class LocalEventEntity(
    @PrimaryKey val id: String,
    val deviceId: String,
    val type: String,
    val payloadJson: String,
    val createdAtMillis: Long,
    val uploaded: Boolean = false
)
