package ru.family.control.core.network

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "dns_domains")
data class DnsDomainEntity(
    @PrimaryKey val id: String,
    val deviceId: String,
    val domain: String,
    val blocked: Boolean,
    val category: String?,
    val recordedAtMillis: Long,
    val uploaded: Boolean = false
)
