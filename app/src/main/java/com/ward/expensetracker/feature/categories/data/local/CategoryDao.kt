package com.ward.expensetracker.feature.categories.data.local

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE, id")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY createdAtUtc ASC, id ASC")
    suspend fun getAll(): List<CategoryEntity>

    @Query(
        "SELECT * FROM categories WHERE archivedAtUtc IS NULL ORDER BY name COLLATE NOCASE, id"
    )
    fun observeActive(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun findById(id: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Query("DELETE FROM categories")
    suspend fun deleteAll(): Int

    /** Returns zero for a missing or archived category; type is intentionally immutable. */
    @Query(
        """
        UPDATE categories
        SET name = :name, updatedAtUtc = :updatedAtUtc
        WHERE id = :id AND archivedAtUtc IS NULL
        """
    )
    suspend fun updateName(id: String, name: String, updatedAtUtc: Long): Int

    /** Returns zero for a missing or already archived category. */
    @Query(
        """
        UPDATE categories
        SET archivedAtUtc = :archivedAtUtc, updatedAtUtc = :archivedAtUtc
        WHERE id = :id AND archivedAtUtc IS NULL
        """
    )
    suspend fun archive(id: String, archivedAtUtc: Long): Int

    /** Returns zero when the category does not exist or is not archived. */
    @Query(
        """
        UPDATE categories
        SET archivedAtUtc = NULL, updatedAtUtc = :updatedAtUtc
        WHERE id = :id AND archivedAtUtc IS NOT NULL
        """
    )
    suspend fun unarchive(id: String, updatedAtUtc: Long): Int
}
