package com.ward.expensetracker.feature.accounts.data.repository

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyExistsException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountNotArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountNotFoundException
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
class RoomAccountRepositoryTest {
    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var repository: RoomAccountRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        repository = RoomAccountRepository(TestDataSpaceFactory.forDatabase(database))
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun observesAllAndActiveAccounts() = runBlocking {
        repository.create(account(id = "cash", name = "Cash"))
        repository.create(account(id = "wallet", name = "Wallet", currency = Currency.SAR))
        repository.archive("wallet", timestamp.plusMillis(1))

        assertEquals(listOf("cash", "wallet"), repository.observeAll().first().map { it.id })
        assertEquals(listOf("cash"), repository.observeActive().first().map { it.id })
    }

    @Test
    fun createsAndGetsAccount() = runBlocking {
        val expected = account()

        repository.create(expected)

        assertEquals(expected, repository.getById(expected.id))
    }

    @Test
    fun duplicateIdUsesDomainException() {
        runBlocking {
            repository.create(account())

            assertThrows(AccountAlreadyExistsException::class.java) {
                runBlocking { repository.create(account(name = "Another name")) }
            }
        }
    }

    @Test
    fun gettingMissingAccountReturnsNull() = runBlocking {
        assertNull(repository.getById("missing"))
    }

    @Test
    fun updatesExistingAccountName() = runBlocking {
        repository.create(account())
        val updatedAt = timestamp.plusMillis(2)

        repository.updateName("account-1", "Updated cash", updatedAt)

        val updated = repository.getById("account-1")!!
        assertEquals("Updated cash", updated.name)
        assertEquals(updatedAt, updated.updatedAt)
        assertEquals(Currency.EGP, updated.currency)
        assertEquals(AccountType.CASH, updated.type)
    }

    @Test
    fun updatingMissingAccountThrowsDomainException() {
        assertThrows(AccountNotFoundException::class.java) {
            runBlocking { repository.updateName("missing", "New name", timestamp) }
        }
    }

    @Test
    fun updatingArchivedAccountThrowsDomainException() {
        runBlocking {
            repository.create(account())
            repository.archive("account-1", timestamp.plusMillis(1))

            assertThrows(AccountAlreadyArchivedException::class.java) {
                runBlocking { repository.updateName("account-1", "Renamed", timestamp.plusMillis(2)) }
            }
        }
    }

    @Test
    fun invalidNameIsRejectedAndDoesNotChangeStoredAccount() = runBlocking {
        repository.create(account())

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.updateName("account-1", " ", timestamp.plusMillis(1)) }
        }

        assertEquals("Cash", repository.getById("account-1")?.name)
    }

    @Test
    fun timestampBeforeCreationIsRejectedWithoutUpdatingAccount() = runBlocking {
        repository.create(account())

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                repository.updateName("account-1", "Updated cash", timestamp.minusMillis(1))
            }
        }

        val unchanged = repository.getById("account-1")!!
        assertEquals("Cash", unchanged.name)
        assertEquals(timestamp, unchanged.updatedAt)
    }

    @Test
    fun archivesExistingAccount() = runBlocking {
        repository.create(account())
        val archivedAt = timestamp.plusMillis(1)

        repository.archive("account-1", archivedAt)

        assertEquals(archivedAt, repository.getById("account-1")?.archivedAt)
        assertEquals(emptyList<Account>(), repository.observeActive().first())
    }

    @Test
    fun archivingMissingAccountThrowsDomainException() {
        assertThrows(AccountNotFoundException::class.java) {
            runBlocking { repository.archive("missing", timestamp) }
        }
    }

    @Test
    fun archivingAlreadyArchivedAccountThrowsDomainException() {
        runBlocking {
            repository.create(account())
            repository.archive("account-1", timestamp.plusMillis(1))

            assertThrows(AccountAlreadyArchivedException::class.java) {
                runBlocking { repository.archive("account-1", timestamp.plusMillis(2)) }
            }
        }
    }

    @Test
    fun unarchivesArchivedAccountRestoringToActive() = runBlocking {
        repository.create(account())
        val archivedAt = timestamp.plusMillis(1)
        repository.archive("account-1", archivedAt)

        val unarchivedAt = timestamp.plusMillis(2)
        repository.unarchive("account-1", unarchivedAt)

        val restored = repository.getById("account-1")
        assertNull(restored?.archivedAt)
        assertEquals(unarchivedAt, restored?.updatedAt)
        assertEquals(listOf(restored), repository.observeActive().first())
    }

    @Test
    fun unarchivingMissingOrActiveAccountThrowsDomainException() = runBlocking {
        assertThrows(AccountNotFoundException::class.java) {
            runBlocking { repository.unarchive("missing", timestamp) }
        }

        repository.create(account())
        assertThrows(AccountNotArchivedException::class.java) {
            runBlocking { repository.unarchive("account-1", timestamp.plusMillis(1)) }
        }
        Unit
    }

    @Test
    fun unarchiveBeforeCreationIsRejectedWithoutModifyingAccount() = runBlocking {
        repository.create(account())
        val archivedAt = timestamp.plusMillis(10)
        repository.archive("account-1", archivedAt)

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.unarchive("account-1", timestamp.minusMillis(1)) }
        }

        val unchanged = repository.getById("account-1")!!
        assertEquals(archivedAt, unchanged.archivedAt)
        assertEquals(archivedAt, unchanged.updatedAt)
    }

    private fun account(
        id: String = "account-1",
        name: String = "Cash",
        type: AccountType = AccountType.CASH,
        currency: Currency = Currency.EGP
    ) = Account(
        id = id,
        name = name,
        type = type,
        currency = currency,
        createdAt = timestamp,
        updatedAt = timestamp
    )

    private companion object {
        val timestamp: Instant = Instant.parse("2026-12-15T10:00:00Z")
    }
}
