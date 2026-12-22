package ru.family.control.core.network

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "dns_policies")
data class DnsPolicyEntity(
    @PrimaryKey val domain: String,
    val mode: String,
    val category: String?,
    val updatedAtMillis: Long
)
