package com.ward.expensetracker.feature.accounts.data.local

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY name COLLATE NOCASE, id")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY createdAtUtc ASC, id ASC")
    suspend fun getAll(): List<AccountEntity>

    @Query(
        "SELECT * FROM accounts WHERE archivedAtUtc IS NULL ORDER BY name COLLATE NOCASE, id"
    )
    fun observeActive(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun findById(id: String): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(accounts: List<AccountEntity>)

    @Query("DELETE FROM accounts")
    suspend fun deleteAll(): Int

    /** Does not update currency or account type. Archived accounts are not renamed. */
    @Query(
        """
        UPDATE accounts
        SET name = :name, updatedAtUtc = :updatedAtUtc
        WHERE id = :id AND archivedAtUtc IS NULL
        """
    )
    suspend fun updateName(id: String, name: String, updatedAtUtc: Long): Int

    /** Returns zero when the account does not exist or is already archived. */
    @Query(
        """
        UPDATE accounts
        SET archivedAtUtc = :archivedAtUtc, updatedAtUtc = :archivedAtUtc
        WHERE id = :id AND archivedAtUtc IS NULL
        """
    )
    suspend fun archive(id: String, archivedAtUtc: Long): Int

    /** Returns zero when the account does not exist or is not archived. */
    @Query(
        """
        UPDATE accounts
        SET archivedAtUtc = NULL, updatedAtUtc = :updatedAtUtc
        WHERE id = :id AND archivedAtUtc IS NOT NULL
        """
    )
    suspend fun unarchive(id: String, updatedAtUtc: Long): Int
}

