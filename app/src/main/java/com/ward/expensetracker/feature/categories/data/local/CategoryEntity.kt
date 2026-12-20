package com.ward.expensetracker.feature.categories.data.local

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * Room representation of a category. Instant values are stored as epoch milliseconds;
 * mapping to/from this entity truncates sub-millisecond precision.
 */
@Entity(
    tableName = "categories",
    indices = [Index(value = ["archivedAtUtc"])]
)
data class CategoryEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val categoryType: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val archivedAtUtc: Long?
)
