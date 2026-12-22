package com.ward.expensetracker.domain.usecase

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountBalancesSnapshot
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.CurrencyMismatchException
import com.ward.expensetracker.domain.model.DuplicateLedgerEntryException
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.MultipleOpeningBalancesException
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.domain.model.UnknownAccountReferenceException
import java.time.Instant
import java.util.EnumMap
import javax.inject.Inject

/**
 * Computes native-currency account balances and per-currency totals from accounts,
 * optional opening balances, and the full transaction ledger.
 *
 * Balances are strictly separated by currency; no combined cross-currency total is produced.
 * Archived accounts retain their historical balances and remain included in per-currency totals.
 */
class CalculateAccountBalancesUseCase @Inject constructor() {
    operator fun invoke(
        accounts: List<Account>,
        transactions: List<Transaction>,
        openingBalances: List<OpeningBalance> = emptyList(),
        asOfExclusive: Instant? = null
    ): AccountBalancesSnapshot {
        val accountsById = LinkedHashMap<String, Account>(accounts.size)
        val minorUnitsByAccountId = LinkedHashMap<String, Long>(accounts.size)

        for (account in accounts) {
            if (accountsById.put(account.id, account) != null) {
                throw DuplicateLedgerEntryException("Duplicate account ID: '${account.id}'")
            }
            minorUnitsByAccountId[account.id] = 0L
        }

        val openingBalanceIds = HashSet<String>(openingBalances.size)
        val accountsWithOpeningBalance = HashSet<String>(openingBalances.size)
        for (openingBalance in openingBalances) {
            if (!openingBalanceIds.add(openingBalance.id)) {
                throw DuplicateLedgerEntryException(
                    "Duplicate opening balance ID: '${openingBalance.id}'"
                )
            }
            if (!accountsWithOpeningBalance.add(openingBalance.accountId)) {
                throw MultipleOpeningBalancesException(
                    "Multiple opening balances found for account '${openingBalance.accountId}'"
                )
            }
            val account = accountsById[openingBalance.accountId]
                ?: throw UnknownAccountReferenceException(
                    "Opening balance '${openingBalance.id}' references unknown account '${openingBalance.accountId}'"
                )
            ensureCurrencyMatches(account, openingBalance.amount.currency, "Opening balance '${openingBalance.id}'")

            if (asOfExclusive == null || openingBalance.effectiveAt.isBefore(asOfExclusive)) {
                addToAccount(minorUnitsByAccountId, account.id, openingBalance.amount.minorUnits)
            }
        }

        val voidedTransferIds = LedgerCalculationSupport.validateLedgerAndFindVoidedTransferIds(transactions)

        for (transaction in transactions) {
            when (transaction) {
                is IncomeTransaction -> {
                    val destination = requireAccount(accountsById, transaction.destinationAccountId, transaction.id)
                    ensureCurrencyMatches(destination, transaction.amount.currency, "Transaction '${transaction.id}'")
                }

                is ExpenseTransaction -> {
                    val source = requireAccount(accountsById, transaction.sourceAccountId, transaction.id)
                    ensureCurrencyMatches(source, transaction.amount.currency, "Transaction '${transaction.id}'")
                }

                is TransferTransaction -> {
                    val source = requireAccount(accountsById, transaction.sourceAccountId, transaction.id)
                    val destination = requireAccount(accountsById, transaction.destinationAccountId, transaction.id)
                    ensureCurrencyMatches(source, transaction.sentAmount.currency, "Transfer '${transaction.id}' sent amount")
                    ensureCurrencyMatches(destination, transaction.receivedAmount.currency, "Transfer '${transaction.id}' received amount")
                }
            }

            if (LedgerCalculationSupport.isExcludedFromCalculations(transaction, voidedTransferIds)) {
                continue
            }
            if (asOfExclusive != null && !transaction.occurredAt.isBefore(asOfExclusive)) {
                continue
            }

            when (transaction) {
                is IncomeTransaction -> {
                    addToAccount(minorUnitsByAccountId, transaction.destinationAccountId, transaction.amount.minorUnits)
                }

                is ExpenseTransaction -> {
                    subtractFromAccount(minorUnitsByAccountId, transaction.sourceAccountId, transaction.amount.minorUnits)
                }

                is TransferTransaction -> {
                    // Always debit exact sentAmount and credit exact receivedAmount; never recalculate from appliedRate.
                    subtractFromAccount(minorUnitsByAccountId, transaction.sourceAccountId, transaction.sentAmount.minorUnits)
                    addToAccount(minorUnitsByAccountId, transaction.destinationAccountId, transaction.receivedAmount.minorUnits)
                }
            }
        }

        val balancesByAccountId = LinkedHashMap<String, Money>(accountsById.size)
        val totalsMinorByCurrency = EnumMap<Currency, Long>(Currency::class.java)

        for ((accountId, account) in accountsById) {
            val minorUnits = minorUnitsByAccountId.getValue(accountId)
            balancesByAccountId[accountId] = Money(minorUnits, account.currency)
            val currentTotal = totalsMinorByCurrency[account.currency] ?: 0L
            totalsMinorByCurrency[account.currency] = Math.addExact(currentTotal, minorUnits)
        }

        val totalsByCurrency = totalsMinorByCurrency.mapValues { (currency, total) ->
            Money(total, currency)
        }

        return AccountBalancesSnapshot(
            balancesByAccountId = balancesByAccountId,
            totalsByCurrency = totalsByCurrency
        )
    }

    private fun requireAccount(
        accountsById: Map<String, Account>,
        accountId: String,
        transactionId: String
    ): Account = accountsById[accountId]
        ?: throw UnknownAccountReferenceException(
            "Transaction '$transactionId' references unknown account '$accountId'"
        )

    private fun ensureCurrencyMatches(account: Account, currency: Currency, context: String) {
        if (account.currency != currency) {
            throw CurrencyMismatchException(
                "$context currency '${currency.code}' does not match account '${account.id}' currency '${account.currency.code}'"
            )
        }
    }

    private fun addToAccount(balances: MutableMap<String, Long>, accountId: String, delta: Long) {
        balances[accountId] = Math.addExact(balances.getValue(accountId), delta)
    }

    private fun subtractFromAccount(balances: MutableMap<String, Long>, accountId: String, delta: Long) {
        balances[accountId] = Math.subtractExact(balances.getValue(accountId), delta)
    }
}
