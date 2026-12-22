package ru.family.control.core.communications

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "communication_events")
data class CommunicationEntity(
    @PrimaryKey val id: String,
    val deviceId: String,
    val type: String,
    val packageName: String?,
    val phoneNumberHash: String?,
    val title: String?,
    val content: String?,
    val isUnknownNumber: Boolean,
    val keywordMatch: String?,
    val createdAtMillis: Long,
    val uploaded: Boolean = false
)
