package ru.family.control.core.policy

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "control_schedules")
data class ControlScheduleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val startMinute: Int,
    val endMinute: Int,
    val daysMask: Int,
    val mode: String,
    val enabled: Boolean
)
