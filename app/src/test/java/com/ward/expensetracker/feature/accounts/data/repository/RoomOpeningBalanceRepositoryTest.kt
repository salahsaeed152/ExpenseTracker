package com.ward.expensetracker.feature.accounts.data.repository

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.core.database.Migration1To2
import com.ward.expensetracker.core.database.Migration2To3
import com.ward.expensetracker.core.database.Migration3To4
import com.ward.expensetracker.core.database.Migration4To5
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAccountArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAccountNotFoundException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAlreadyExistsException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAlreadyExistsForAccountException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceCurrencyMismatchException
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class RoomOpeningBalanceRepositoryTest {
    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var accountRepository: RoomAccountRepository
    private lateinit var repository: RoomOpeningBalanceRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        val dataSpaceManager = TestDataSpaceFactory.forDatabase(database)
        accountRepository = RoomAccountRepository(dataSpaceManager)
        repository = RoomOpeningBalanceRepository(dataSpaceManager)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun createsGetsAndObservesPositiveZeroAndNegativeOpeningBalances() = runBlocking {
        accountRepository.create(account(id = "acc-pos", currency = Currency.EGP))
        accountRepository.create(account(id = "acc-zero", currency = Currency.SAR))
        accountRepository.create(account(id = "acc-neg", currency = Currency.USD))

        val positive = openingBalance("ob-pos", "acc-pos", 50_000L, Currency.EGP, timestamp.plusSeconds(30))
        val zero = openingBalance("ob-zero", "acc-zero", 0L, Currency.SAR, timestamp.plusSeconds(10))
        val negative = openingBalance("ob-neg", "acc-neg", -12_500L, Currency.USD, timestamp)

        repository.create(positive)
        repository.create(zero)
        repository.create(negative)

        assertEquals(positive, repository.getById("ob-pos"))
        assertEquals(zero, repository.getByAccountId("acc-zero"))
        assertEquals(negative, repository.getById("ob-neg"))
        assertEquals(listOf(negative, zero, positive), repository.observeAll().first())
    }

    @Test
    fun gettingMissingIdOrAccountReturnsNull() = runBlocking {
        assertNull(repository.getById("missing"))
        assertNull(repository.getByAccountId("missing"))
    }

    @Test
    fun duplicateIdThrowsTypedException() = runBlocking {
        accountRepository.create(account(id = "acc-1"))
        accountRepository.create(account(id = "acc-2"))
        val original = openingBalance(id = "ob-1", accountId = "acc-1", minorUnits = 1_000L)
        repository.create(original)

        assertThrows(OpeningBalanceAlreadyExistsException::class.java) {
            runBlocking {
                repository.create(openingBalance(id = "ob-1", accountId = "acc-2", minorUnits = 2_000L))
            }
        }

        assertEquals(original, repository.getById("ob-1"))
        assertNull(repository.getByAccountId("acc-2"))
    }

    @Test
    fun duplicateAccountThrowsTypedException() = runBlocking {
        accountRepository.create(account(id = "acc-1"))
        val original = openingBalance(id = "ob-1", accountId = "acc-1", minorUnits = 1_000L)
        repository.create(original)

        assertThrows(OpeningBalanceAlreadyExistsForAccountException::class.java) {
            runBlocking {
                repository.create(openingBalance(id = "ob-2", accountId = "acc-1", minorUnits = 2_000L))
            }
        }

        assertEquals(original, repository.getByAccountId("acc-1"))
        assertNull(repository.getById("ob-2"))
    }

    @Test
    fun unknownAccountThrowsTypedException() {
        assertThrows(OpeningBalanceAccountNotFoundException::class.java) {
            runBlocking {
                repository.create(openingBalance(id = "ob-1", accountId = "missing"))
            }
        }
    }

    @Test
    fun archivedAccountIsRejectedOnCreate() = runBlocking {
        accountRepository.create(account(id = "acc-archived"))
        accountRepository.archive("acc-archived", timestamp.plusSeconds(5))

        assertThrows(OpeningBalanceAccountArchivedException::class.java) {
            runBlocking {
                repository.create(openingBalance(id = "ob-1", accountId = "acc-archived"))
            }
        }

        assertNull(repository.getById("ob-1"))
        assertNull(repository.getByAccountId("acc-archived"))
    }

    @Test
    fun currencyMismatchThrowsTypedException() = runBlocking {
        accountRepository.create(account(id = "acc-egp", currency = Currency.EGP))

        assertThrows(OpeningBalanceCurrencyMismatchException::class.java) {
            runBlocking {
                repository.create(
                    openingBalance(id = "ob-1", accountId = "acc-egp", currency = Currency.USD)
                )
            }
        }

        assertNull(repository.getById("ob-1"))
    }

    @Test
    fun archivingAccountAfterCreationPreservesOpeningBalance() = runBlocking {
        accountRepository.create(account(id = "acc-1"))
        val created = openingBalance(id = "ob-1", accountId = "acc-1", minorUnits = 33_300L)
        repository.create(created)

        accountRepository.archive("acc-1", timestamp.plusSeconds(60))

        assertEquals(created, repository.getById("ob-1"))
        assertEquals(created, repository.getByAccountId("acc-1"))
        assertEquals(listOf(created), repository.observeAll().first())
    }

    @Test
    fun persistsAcrossFileBackedDatabaseRecreation() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val databaseName = "opening_balance_repo_reopen_test.db"
        context.deleteDatabase(databaseName)

        val expected = openingBalance(id = "ob-file", accountId = "acc-file", minorUnits = -999L, currency = Currency.USD)
        var reopened = openFileDatabase(databaseName)
        try {
            val firstSpace = TestDataSpaceFactory.forDatabase(reopened)
            RoomAccountRepository(firstSpace).create(account(id = "acc-file", currency = Currency.USD))
            RoomOpeningBalanceRepository(firstSpace).create(expected)
            reopened.close()

            reopened = openFileDatabase(databaseName)
            val reopenedRepository = RoomOpeningBalanceRepository(TestDataSpaceFactory.forDatabase(reopened))
            assertEquals(expected, reopenedRepository.getById("ob-file"))
            assertEquals(expected, reopenedRepository.getByAccountId("acc-file"))
            assertEquals(listOf(expected), reopenedRepository.observeAll().first())
        } finally {
            reopened.close()
            context.deleteDatabase(databaseName)
        }
    }

    private fun openFileDatabase(name: String): ExpenseTrackerDatabase =
        Room.databaseBuilder<ExpenseTrackerDatabase>(RuntimeEnvironment.getApplication(), name)
            .setDriver(AndroidSQLiteDriver())
            .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5)
            .build()

    private fun account(
        id: String = "acc-1",
        currency: Currency = Currency.EGP
    ) = Account(
        id = id,
        name = "Account $id",
        type = AccountType.CASH,
        currency = currency,
        createdAt = timestamp,
        updatedAt = timestamp
    )

    private fun openingBalance(
        id: String = "ob-1",
        accountId: String = "acc-1",
        minorUnits: Long = 10_000L,
        currency: Currency = Currency.EGP,
        effectiveAt: Instant = timestamp,
        createdAt: Instant = timestamp
    ) = OpeningBalance(
        id = id,
        accountId = accountId,
        amount = Money(minorUnits, currency),
        effectiveAt = effectiveAt,
        createdAt = createdAt
    )

    private companion object {
        val timestamp: Instant = Instant.parse("2026-12-15T10:00:00Z")
    }
}
