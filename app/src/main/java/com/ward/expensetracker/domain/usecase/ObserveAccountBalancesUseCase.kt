package com.ward.expensetracker.domain.usecase

import com.ward.expensetracker.domain.model.AccountBalancesSnapshot
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceRepository
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Reactively computes native-currency account balances and per-currency totals whenever the full
 * account list, full transaction ledger, or opening balances change.
 *
 * Uses `observeAll()` on all three repositories so archived accounts, their opening balances, and
 * full-ledger validation (including voided parent transfers) remain intact. All calculation and
 * validation logic is delegated to [CalculateAccountBalancesUseCase]; upstream and validation
 * exceptions propagate unchanged to callers.
 *
 * Caveat: `accountRepository.observeAll()`, `transactionRepository.observeAll()`, and
 * `openingBalanceRepository.observeAll()` are separate Room table observers rather than a single
 * atomic SQLite snapshot. Current UI write paths enforce account creation before child writes, no
 * account deletion (`ForeignKey.RESTRICT`), and immutable account currencies, so transient skew is
 * unlikely in normal interactive usage. Future bulk-import or restore flows performing back-to-back
 * account and child writes could theoretically observe a transaction or opening balance before its
 * account emission and trigger a transient `UnknownAccountReferenceException`.
 */
class ObserveAccountBalancesUseCase @Inject constructor(
    private val accountRepository: AccountRepository,
    private val transactionRepository: TransactionRepository,
    private val openingBalanceRepository: OpeningBalanceRepository,
    private val calculateAccountBalancesUseCase: CalculateAccountBalancesUseCase
) {
    operator fun invoke(
        asOfExclusive: Instant? = null
    ): Flow<AccountBalancesSnapshot> = combine(
        accountRepository.observeAll(),
        transactionRepository.observeAll(),
        openingBalanceRepository.observeAll()
    ) { accounts, transactions, openingBalances ->
        calculateAccountBalancesUseCase(
            accounts = accounts,
            transactions = transactions,
            openingBalances = openingBalances,
            asOfExclusive = asOfExclusive
        )
    }.distinctUntilChanged()
}
