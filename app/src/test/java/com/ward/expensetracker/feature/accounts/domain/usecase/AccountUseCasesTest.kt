package com.ward.expensetracker.feature.accounts.domain.usecase

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class AccountUseCasesTest {
    @Test
    fun observeAllAccountsDelegatesAndPreservesFlowEmissions() = runBlocking {
        val first = listOf(account(id = "cash"))
        val second = listOf(account(id = "cash"), account(id = "bank", type = AccountType.BANK))
        val fake = FakeAccountRepository().apply {
            allAccountsFlow = flowOf(first, second)
        }
        val useCase = ObserveAllAccountsUseCase(fake)

        val resultFlow = useCase()

        assertSame(fake.allAccountsFlow, resultFlow)
        assertEquals(listOf(first, second), resultFlow.toList())
        assertEquals(1, fake.observeAllCalls)
    }

    @Test
    fun observeActiveAccountsDelegatesAndPreservesFlowEmissions() = runBlocking {
        val active = listOf(account(id = "cash"))
        val fake = FakeAccountRepository().apply {
            activeAccountsFlow = flowOf(emptyList(), active)
        }
        val useCase = ObserveActiveAccountsUseCase(fake)

        val resultFlow = useCase()

        assertSame(fake.activeAccountsFlow, resultFlow)
        assertEquals(listOf(emptyList<Account>(), active), resultFlow.toList())
        assertEquals(1, fake.observeActiveCalls)
    }

    @Test
    fun getAccountByIdForwardsIdAndPreservesNullableResult() = runBlocking {
        val fake = FakeAccountRepository()
        val useCase = GetAccountByIdUseCase(fake)

        assertNull(useCase("missing"))
        assertEquals("missing", fake.lastLookedUpId)

        fake.accountResult = account()
        assertEquals(fake.accountResult, useCase("account-1"))
        assertEquals("account-1", fake.lastLookedUpId)
    }

    @Test
    fun createAccountForwardsAccount() = runBlocking {
        val fake = FakeAccountRepository()
        val account = account()

        CreateAccountUseCase(fake)(account)

        assertEquals(account, fake.createdAccount)
        assertEquals(1, fake.createCalls)
    }

    @Test
    fun updateAccountNameForwardsAllArguments() = runBlocking {
        val fake = FakeAccountRepository()
        val updatedAt = timestamp.plusSeconds(10)

        UpdateAccountNameUseCase(fake)("account-1", "New name", updatedAt)

        assertEquals("account-1", fake.updatedAccountId)
        assertEquals("New name", fake.updatedName)
        assertEquals(updatedAt, fake.nameUpdatedAt)
        assertEquals(1, fake.updateNameCalls)
    }

    @Test
    fun archiveAccountForwardsAllArguments() = runBlocking {
        val fake = FakeAccountRepository()
        val archivedAt = timestamp.plusSeconds(20)

        ArchiveAccountUseCase(fake)("account-1", archivedAt)

        assertEquals("account-1", fake.archivedAccountId)
        assertEquals(archivedAt, fake.accountArchivedAt)
        assertEquals(1, fake.archiveCalls)
    }

    @Test
    fun unarchiveAccountForwardsArguments() = runBlocking {
        val fake = FakeAccountRepository()
        val unarchivedAt = timestamp.plusSeconds(15)

        UnarchiveAccountUseCase(fake)("account-1", unarchivedAt)

        assertEquals("account-1", fake.unarchivedAccountId)
        assertEquals(unarchivedAt, fake.accountUnarchivedAt)
        assertEquals(1, fake.unarchiveCalls)
    }

    @Test
    fun repositoryExceptionsPropagateUnchanged() {
        val failure = IllegalStateException("repository failure")
        val fake = FakeAccountRepository().apply {
            getFailure = failure
            createFailure = failure
            updateNameFailure = failure
            archiveFailure = failure
            unarchiveFailure = failure
            allAccountsFlow = flow { throw failure }
            activeAccountsFlow = flow { throw failure }
        }

        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { GetAccountByIdUseCase(fake)("account-1") }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { CreateAccountUseCase(fake)(account()) }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { UpdateAccountNameUseCase(fake)("account-1", "Name", timestamp) }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { ArchiveAccountUseCase(fake)("account-1", timestamp) }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { UnarchiveAccountUseCase(fake)("account-1", timestamp) }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { ObserveAllAccountsUseCase(fake)().toList() }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { ObserveActiveAccountsUseCase(fake)().toList() }
        })
    }

    private fun account(
        id: String = "account-1",
        type: AccountType = AccountType.CASH
    ) = Account(
        id = id,
        name = "Account $id",
        type = type,
        currency = Currency.EGP,
        createdAt = timestamp,
        updatedAt = timestamp
    )

    private class FakeAccountRepository : AccountRepository {
        var allAccountsFlow: Flow<List<Account>> = emptyFlow()
        var activeAccountsFlow: Flow<List<Account>> = emptyFlow()
        var accountResult: Account? = null

        var observeAllCalls = 0
        var observeActiveCalls = 0
        var createCalls = 0
        var updateNameCalls = 0
        var archiveCalls = 0
        var unarchiveCalls = 0

        var lastLookedUpId: String? = null
        var createdAccount: Account? = null
        var updatedAccountId: String? = null
        var updatedName: String? = null
        var nameUpdatedAt: Instant? = null
        var archivedAccountId: String? = null
        var accountArchivedAt: Instant? = null
        var unarchivedAccountId: String? = null
        var accountUnarchivedAt: Instant? = null

        var getFailure: RuntimeException? = null
        var createFailure: RuntimeException? = null
        var updateNameFailure: RuntimeException? = null
        var archiveFailure: RuntimeException? = null
        var unarchiveFailure: RuntimeException? = null

        override fun observeAll(): Flow<List<Account>> {
            observeAllCalls++
            return allAccountsFlow
        }

        override fun observeActive(): Flow<List<Account>> {
            observeActiveCalls++
            return activeAccountsFlow
        }

        override suspend fun getById(id: String): Account? {
            lastLookedUpId = id
            getFailure?.let { throw it }
            return accountResult
        }

        override suspend fun create(account: Account) {
            createCalls++
            createFailure?.let { throw it }
            createdAccount = account
        }

        override suspend fun updateName(id: String, name: String, updatedAt: Instant) {
            updateNameCalls++
            updateNameFailure?.let { throw it }
            updatedAccountId = id
            updatedName = name
            nameUpdatedAt = updatedAt
        }

        override suspend fun archive(id: String, archivedAt: Instant) {
            archiveCalls++
            archiveFailure?.let { throw it }
            archivedAccountId = id
            accountArchivedAt = archivedAt
        }

        override suspend fun unarchive(id: String, unarchivedAt: Instant) {
            unarchiveCalls++
            unarchiveFailure?.let { throw it }
            unarchivedAccountId = id
            accountUnarchivedAt = unarchivedAt
        }
    }

    private companion object {
        val timestamp = Instant.parse("2026-12-15T10:00:00Z")
    }
}
