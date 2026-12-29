package com.ward.expensetracker.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query

@Dao
interface InitializationMarkerDao {
    @Query("SELECT * FROM initialization_markers WHERE `key` = :key")
    suspend fun findByKey(key: String): InitializationMarkerEntity?

    @Query("SELECT * FROM initialization_markers ORDER BY `key` ASC")
    suspend fun getAll(): List<InitializationMarkerEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(markers: List<InitializationMarkerEntity>)

    @Query("DELETE FROM initialization_markers")
    suspend fun deleteAll(): Int
}
