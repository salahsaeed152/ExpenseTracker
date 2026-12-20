package com.ward.expensetracker.core.database

import androidx.room3.Dao
import androidx.room3.Query

@Dao
interface InitializationMarkerDao {
    @Query("SELECT * FROM initialization_markers WHERE `key` = :key")
    suspend fun findByKey(key: String): InitializationMarkerEntity?
}
