package com.ward.expensetracker.feature.accounts.data.local

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class AccountDaoTest {
    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var dao: AccountDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        dao = database.accountDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun insertsAndRetrievesAccount() = runBlocking {
        val expected = account().toEntity()

        dao.insert(expected)

        assertEquals(expected, dao.findById(expected.id))
    }

    @Test
    fun duplicateIdIsRejectedWithoutReplacingExistingAccount() = runBlocking {
        dao.insert(account().toEntity())

        assertThrows(RuntimeException::class.java) {
            runBlocking { dao.insert(account(name = "Replacement").toEntity()) }
        }

        assertEquals("Cash", dao.findById("account-1")?.name)
    }

    @Test
    fun observesAllAccountsAndOnlyActiveAccounts() = runBlocking {
        dao.insert(account(id = "active", name = "Cash").toEntity())
        dao.insert(account(id = "archived", name = "Old wallet", archivedAt = timestamp).toEntity())

        assertEquals(listOf("active", "archived"), dao.observeAll().first().map { it.id })
        assertEquals(listOf("active"), dao.observeActive().first().map { it.id })
    }

    @Test
    fun updateNameLeavesCurrencyAndAccountTypeUnchanged() = runBlocking {
        val original = account(type = AccountType.WALLET, currency = Currency.SAR)
        dao.insert(original.toEntity())

        val rowsChanged = dao.updateName("account-1", "Saudi wallet", timestamp.plusMillis(1).toEpochMilli())
        val updated = dao.findById("account-1")!!.toDomain()

        assertEquals(1, rowsChanged)
        assertEquals("Saudi wallet", updated.name)
        assertEquals(Currency.SAR, updated.currency)
        assertEquals(AccountType.WALLET, updated.type)
    }

    @Test
    fun archiveRemovesAccountFromActiveQueryButRetainsItInStorage() = runBlocking {
        dao.insert(account().toEntity())

        assertEquals(1, dao.archive("account-1", timestamp.plusMillis(1).toEpochMilli()))
        assertEquals(0, dao.archive("account-1", timestamp.plusMillis(2).toEpochMilli()))
        assertNotNull(dao.findById("account-1")?.archivedAtUtc)
        assertEquals(0, dao.observeActive().first().size)
        assertEquals(1, dao.observeAll().first().size)
    }

    @Test
    fun unarchiveRequiresExistingArchivedAccountAndRepeatedUnarchiveReturnsZero() = runBlocking {
        dao.insert(account().toEntity())
        dao.archive("account-1", timestamp.plusMillis(1).toEpochMilli())

        val unarchivedAt = timestamp.plusMillis(2)
        assertEquals(0, dao.unarchive("missing", unarchivedAt.toEpochMilli()))
        assertEquals(1, dao.unarchive("account-1", unarchivedAt.toEpochMilli()))
        assertEquals(0, dao.unarchive("account-1", unarchivedAt.plusMillis(1).toEpochMilli()))
        assertNull(dao.findById("account-1")?.archivedAtUtc)
        assertEquals(unarchivedAt.toEpochMilli(), dao.findById("account-1")?.updatedAtUtc)
        assertEquals(1, dao.observeActive().first().size)
    }

    @Test
    fun mapsAccountAndPreservesEpochMillisecondTimestamps() {
        val created = Instant.parse("2026-12-15T10:00:00.123Z")
        val archived = Instant.parse("2026-12-15T11:00:00.456Z")
        val expected = account(
            createdAt = created,
            updatedAt = archived,
            archivedAt = archived
        )

        val mapped = expected.toEntity().toDomain()

        assertEquals(expected, mapped)
        assertEquals(created.toEpochMilli(), expected.toEntity().createdAtUtc)
        assertEquals(archived.toEpochMilli(), expected.toEntity().archivedAtUtc)
    }

    @Test
    fun unknownPersistedCurrencyFailsClearly() {
        val entity = account().toEntity().copy(currencyCode = "XXX")

        val error = assertThrows(IllegalStateException::class.java) { entity.toDomain() }

        assertEquals("Unknown persisted currency code: 'XXX'", error.message)
    }

    @Test
    fun unknownPersistedAccountTypeFailsClearly() {
        val entity = account().toEntity().copy(accountType = "CREDIT_CARD")

        val error = assertThrows(IllegalStateException::class.java) { entity.toDomain() }

        assertEquals("Unknown persisted account type: 'CREDIT_CARD'", error.message)
    }

    private fun account(
        id: String = "account-1",
        name: String = "Cash",
        type: AccountType = AccountType.CASH,
        currency: Currency = Currency.EGP,
        createdAt: Instant = timestamp,
        updatedAt: Instant = timestamp,
        archivedAt: Instant? = null
    ) = Account(id, name, type, currency, createdAt, updatedAt, archivedAt)

    private companion object {
        val timestamp: Instant = Instant.parse("2026-12-15T10:00:00Z")
    }
}
