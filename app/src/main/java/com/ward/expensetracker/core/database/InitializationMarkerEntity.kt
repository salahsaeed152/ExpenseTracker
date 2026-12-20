package com.ward.expensetracker.core.database

import androidx.room3.Entity
import androidx.room3.PrimaryKey

/** Persistent one-time database initialization marker. */
@Entity(tableName = "initialization_markers")
data class InitializationMarkerEntity(
    @PrimaryKey
    val key: String,
    val completedAtUtc: Long
)
