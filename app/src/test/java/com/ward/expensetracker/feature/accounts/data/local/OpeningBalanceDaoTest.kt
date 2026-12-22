package com.ward.expensetracker.feature.accounts.data.local

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.database.Migration1To2
import com.ward.expensetracker.core.database.Migration2To3
import com.ward.expensetracker.core.database.Migration3To4
import com.ward.expensetracker.core.database.Migration4To5
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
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
class OpeningBalanceDaoTest {
    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var accountDao: AccountDao
    private lateinit var openingBalanceDao: OpeningBalanceDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        accountDao = database.accountDao()
        openingBalanceDao = database.openingBalanceDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun insertsAndRetrievesByIdAndAccountId() = runBlocking {
        accountDao.insert(account(id = "acc-1").toEntity())
        val expected = openingBalance(id = "ob-1", accountId = "acc-1", minorUnits = 25_000L).toEntity()

        openingBalanceDao.insert(expected)

        assertEquals(expected, openingBalanceDao.findById("ob-1"))
        assertEquals(expected, openingBalanceDao.findByAccountId("acc-1"))
        assertNull(openingBalanceDao.findById("missing"))
        assertNull(openingBalanceDao.findByAccountId("missing"))
    }

    @Test
    fun observesAllOrderedByEffectiveAtThenId() = runBlocking {
        accountDao.insert(account(id = "acc-a").toEntity())
        accountDao.insert(account(id = "acc-b").toEntity())
        accountDao.insert(account(id = "acc-c").toEntity())

        val late = openingBalance(
            id = "ob-late",
            accountId = "acc-a",
            minorUnits = 10_000L,
            effectiveAt = timestamp.plusSeconds(60)
        ).toEntity()
        val earlyB = openingBalance(
            id = "ob-b",
            accountId = "acc-b",
            minorUnits = 0L,
            effectiveAt = timestamp
        ).toEntity()
        val earlyA = openingBalance(
            id = "ob-a",
            accountId = "acc-c",
            minorUnits = -5_000L,
            effectiveAt = timestamp
        ).toEntity()

        openingBalanceDao.insert(late)
        openingBalanceDao.insert(earlyB)
        openingBalanceDao.insert(earlyA)

        assertEquals(
            listOf("ob-a", "ob-b", "ob-late"),
            openingBalanceDao.observeAll().first().map { it.id }
        )
    }

    @Test
    fun supportsPositiveZeroAndNegativeAmounts() = runBlocking {
        accountDao.insert(account(id = "acc-pos", currency = Currency.EGP).toEntity())
        accountDao.insert(account(id = "acc-zero", currency = Currency.SAR).toEntity())
        accountDao.insert(account(id = "acc-neg", currency = Currency.USD).toEntity())

        val positive = openingBalance("ob-pos", "acc-pos", 123_456L, Currency.EGP)
        val zero = openingBalance("ob-zero", "acc-zero", 0L, Currency.SAR)
        val negative = openingBalance("ob-neg", "acc-neg", -98_765L, Currency.USD)

        openingBalanceDao.insert(positive.toEntity())
        openingBalanceDao.insert(zero.toEntity())
        openingBalanceDao.insert(negative.toEntity())

        assertEquals(positive, openingBalanceDao.findById("ob-pos")?.toDomain())
        assertEquals(zero, openingBalanceDao.findById("ob-zero")?.toDomain())
        assertEquals(negative, openingBalanceDao.findById("ob-neg")?.toDomain())
    }

    @Test
    fun duplicatePrimaryKeyIsRejectedWithoutReplacingExistingRow() = runBlocking {
        accountDao.insert(account(id = "acc-1").toEntity())
        accountDao.insert(account(id = "acc-2").toEntity())
        val original = openingBalance(id = "ob-1", accountId = "acc-1", minorUnits = 10_000L).toEntity()
        openingBalanceDao.insert(original)

        assertThrows(RuntimeException::class.java) {
            runBlocking {
                openingBalanceDao.insert(
                    openingBalance(id = "ob-1", accountId = "acc-2", minorUnits = 99_000L).toEntity()
                )
            }
        }

        assertEquals(original, openingBalanceDao.findById("ob-1"))
    }

    @Test
    fun duplicateAccountIdIsRejectedByUniqueIndex() = runBlocking {
        accountDao.insert(account(id = "acc-1").toEntity())
        val original = openingBalance(id = "ob-1", accountId = "acc-1", minorUnits = 10_000L).toEntity()
        openingBalanceDao.insert(original)

        assertThrows(RuntimeException::class.java) {
            runBlocking {
                openingBalanceDao.insert(
                    openingBalance(id = "ob-2", accountId = "acc-1", minorUnits = 20_000L).toEntity()
                )
            }
        }

        assertEquals(original, openingBalanceDao.findByAccountId("acc-1"))
        assertNull(openingBalanceDao.findById("ob-2"))
    }

    @Test
    fun unknownAccountIdIsRejectedByForeignKey() {
        assertThrows(RuntimeException::class.java) {
            runBlocking {
                openingBalanceDao.insert(
                    openingBalance(id = "ob-orphan", accountId = "missing-account", minorUnits = 1_000L).toEntity()
                )
            }
        }
    }

    @Test
    fun archivingAccountRetainsOpeningBalance() = runBlocking {
        accountDao.insert(account(id = "acc-1").toEntity())
        val entry = openingBalance(id = "ob-1", accountId = "acc-1", minorUnits = 15_000L).toEntity()
        openingBalanceDao.insert(entry)

        val changed = accountDao.archive("acc-1", timestamp.plusSeconds(10).toEpochMilli())

        assertEquals(1, changed)
        assertNotNull(accountDao.findById("acc-1")?.archivedAtUtc)
        assertEquals(entry, openingBalanceDao.findByAccountId("acc-1"))
    }

    @Test
    fun persistsAcrossFileBackedDatabaseReopen() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val databaseName = "opening_balance_dao_reopen_test.db"
        context.deleteDatabase(databaseName)

        val expected = openingBalance(id = "ob-persisted", accountId = "acc-1", minorUnits = -4_250L)
        var reopened = openFileDatabase(databaseName)
        try {
            reopened.accountDao().insert(account(id = "acc-1").toEntity())
            reopened.openingBalanceDao().insert(expected.toEntity())
            reopened.close()

            reopened = openFileDatabase(databaseName)
            assertEquals(expected, reopened.openingBalanceDao().findById("ob-persisted")?.toDomain())
            assertEquals(expected, reopened.openingBalanceDao().findByAccountId("acc-1")?.toDomain())
        } finally {
            reopened.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun mapsAndPreservesEpochMillisecondTimestamps() {
        val effectiveAt = Instant.parse("2026-12-15T10:00:00.123Z")
        val createdAt = Instant.parse("2026-12-15T11:00:00.456Z")
        val expected = OpeningBalance(
            id = "ob-ts",
            accountId = "acc-1",
            amount = Money(-750L, Currency.SAR),
            effectiveAt = effectiveAt,
            createdAt = createdAt
        )

        val entity = expected.toEntity()
        assertEquals(effectiveAt.toEpochMilli(), entity.effectiveAtUtc)
        assertEquals(createdAt.toEpochMilli(), entity.createdAtUtc)
        assertEquals(expected, entity.toDomain())
    }

    @Test
    fun unknownPersistedCurrencyFailsClearly() {
        val entity = openingBalance().toEntity().copy(amountCurrencyCode = "XXX")

        val error = assertThrows(IllegalStateException::class.java) { entity.toDomain() }

        assertEquals("Unknown persisted currency code: 'XXX'", error.message)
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
