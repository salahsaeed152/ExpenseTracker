package com.ward.expensetracker.feature.transactions.data.local

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY occurredAtUtc DESC, createdAtUtc DESC, id")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY createdAtUtc ASC, id ASC")
    suspend fun getAll(): List<TransactionEntity>

    @Query(
        """
        SELECT * FROM transactions
        WHERE sourceAccountId = :accountId OR destinationAccountId = :accountId
        ORDER BY occurredAtUtc DESC, createdAtUtc DESC, id
        """
    )
    fun observeForAccount(accountId: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun findById(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE transferFeeForId = :transferId")
    suspend fun findTransferFeeForId(transferId: String): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(transactions: List<TransactionEntity>)

    @Query("DELETE FROM transactions WHERE transferFeeForId IS NOT NULL")
    suspend fun deleteTransferFeeTransactions(): Int

    @Query("DELETE FROM transactions WHERE transferFeeForId IS NULL")
    suspend fun deleteNonFeeTransactions(): Int

    /** Voids a posted transaction by changing only voidedAtUtc; 0 means missing/already voided/invalid time. */
    @Query(
        """
        UPDATE transactions
        SET voidedAtUtc = :voidedAtUtc
        WHERE id = :id AND voidedAtUtc IS NULL AND createdAtUtc <= :voidedAtUtc
        """
    )
    suspend fun voidTransaction(id: String, voidedAtUtc: Long): Int
}
