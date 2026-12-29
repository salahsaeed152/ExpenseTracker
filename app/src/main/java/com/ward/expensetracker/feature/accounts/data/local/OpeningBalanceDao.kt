package com.ward.expensetracker.feature.accounts.data.local

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface OpeningBalanceDao {
    @Query("SELECT * FROM opening_balances ORDER BY effectiveAtUtc ASC, id ASC")
    fun observeAll(): Flow<List<OpeningBalanceEntity>>

    @Query("SELECT * FROM opening_balances ORDER BY createdAtUtc ASC, id ASC")
    suspend fun getAll(): List<OpeningBalanceEntity>

    @Query("SELECT * FROM opening_balances WHERE id = :id")
    suspend fun findById(id: String): OpeningBalanceEntity?

    @Query("SELECT * FROM opening_balances WHERE accountId = :accountId")
    suspend fun findByAccountId(accountId: String): OpeningBalanceEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: OpeningBalanceEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entities: List<OpeningBalanceEntity>)

    @Query("DELETE FROM opening_balances")
    suspend fun deleteAll(): Int
}
