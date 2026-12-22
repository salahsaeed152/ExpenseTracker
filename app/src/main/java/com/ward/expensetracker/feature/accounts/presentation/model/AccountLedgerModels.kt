package com.ward.expensetracker.feature.accounts.presentation.model

import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryFilter
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryItemUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryMapper
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTypeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class AccountLedgerFilter(
    val type: TransactionHistoryTypeFilter = TransactionHistoryTypeFilter.ALL,
    val showVoided: Boolean = true
)

data class AccountOpeningBalanceSummaryUiModel(
    val id: String,
    val amount: MoneyUiModel,
    val formattedAmount: String,
    val effectiveAt: Instant,
    val createdAt: Instant
)

sealed interface AccountLedgerEntryUiModel {
    val stableKey: String
    val entryTimestamp: Instant
    val createdAt: Instant

    data class TransactionEntry(
        val item: TransactionHistoryItemUiModel
    ) : AccountLedgerEntryUiModel {
        override val stableKey: String
            get() = "tx_${item.id}"

        override val entryTimestamp: Instant
            get() = item.occurredAt

        override val createdAt: Instant
            get() = item.createdAt
    }

    data class OpeningBalanceEntry(
        val id: String,
        val accountId: String,
        val accountName: String,
        val amount: MoneyUiModel,
        val formattedAmount: String,
        val effectiveAt: Instant,
        override val createdAt: Instant
    ) : AccountLedgerEntryUiModel {
        val isPositive: Boolean
            get() = amount.minorUnits > 0L

        val isNegative: Boolean
            get() = amount.minorUnits < 0L

        val isZero: Boolean
            get() = amount.minorUnits == 0L

        override val stableKey: String
            get() = "ob_$id"

        override val entryTimestamp: Instant
            get() = effectiveAt
    }
}

data class AccountLedgerDateGroup(
    val date: LocalDate,
    val entries: List<AccountLedgerEntryUiModel>
)

object AccountLedgerMapper {
    fun formatOpeningBalance(amount: Money): String {
        val prefix = if (amount.minorUnits > 0L) "+" else ""
        return MoneyFormatter.format(amount, prefix = prefix)
    }

    fun mapOpeningBalanceSummary(openingBalance: OpeningBalance): AccountOpeningBalanceSummaryUiModel =
        AccountOpeningBalanceSummaryUiModel(
            id = openingBalance.id,
            amount = MoneyUiModel(
                minorUnits = openingBalance.amount.minorUnits,
                currency = openingBalance.amount.currency
            ),
            formattedAmount = formatOpeningBalance(openingBalance.amount),
            effectiveAt = openingBalance.effectiveAt,
            createdAt = openingBalance.createdAt
        )

    fun map(
        account: Account,
        transactions: List<Transaction>,
        openingBalance: OpeningBalance?,
        accountsById: Map<String, Account>,
        categoriesById: Map<String, Category>,
        filter: AccountLedgerFilter = AccountLedgerFilter(),
        categoriesObserved: Boolean = true
    ): List<AccountLedgerEntryUiModel> {
        val mappedTransactions = TransactionHistoryMapper.map(
            transactions = transactions,
            accountsById = accountsById,
            categoriesById = categoriesById,
            filter = TransactionHistoryFilter(
                type = filter.type,
                accountId = account.id,
                showVoided = filter.showVoided
            ),
            perspectiveAccountId = account.id,
            categoriesObserved = categoriesObserved
        )

        val entries = ArrayList<AccountLedgerEntryUiModel>(mappedTransactions.size + 1)
        for (item in mappedTransactions) {
            entries.add(AccountLedgerEntryUiModel.TransactionEntry(item))
        }

        if (filter.type == TransactionHistoryTypeFilter.ALL &&
            openingBalance != null &&
            openingBalance.accountId == account.id
        ) {
            entries.add(
                AccountLedgerEntryUiModel.OpeningBalanceEntry(
                    id = openingBalance.id,
                    accountId = openingBalance.accountId,
                    accountName = account.name,
                    amount = MoneyUiModel(
                        minorUnits = openingBalance.amount.minorUnits,
                        currency = openingBalance.amount.currency
                    ),
                    formattedAmount = formatOpeningBalance(openingBalance.amount),
                    effectiveAt = openingBalance.effectiveAt,
                    createdAt = openingBalance.createdAt
                )
            )
        }

        entries.sortWith(LEDGER_ENTRY_COMPARATOR)
        return entries
    }

    fun groupByLocalDate(
        entries: List<AccountLedgerEntryUiModel>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<AccountLedgerDateGroup> {
        if (entries.isEmpty()) return emptyList()
        val grouped = LinkedHashMap<LocalDate, MutableList<AccountLedgerEntryUiModel>>()
        for (entry in entries) {
            val localDate = entry.entryTimestamp.atZone(zoneId).toLocalDate()
            grouped.getOrPut(localDate) { mutableListOf() }.add(entry)
        }
        return grouped.entries.map { (date, dateEntries) ->
            AccountLedgerDateGroup(date = date, entries = dateEntries)
        }
    }

    private val LEDGER_ENTRY_COMPARATOR: Comparator<AccountLedgerEntryUiModel> =
        compareByDescending<AccountLedgerEntryUiModel> { it.entryTimestamp }
            .thenBy { entry ->
                when (entry) {
                    is AccountLedgerEntryUiModel.TransactionEntry -> 0
                    is AccountLedgerEntryUiModel.OpeningBalanceEntry -> 1
                }
            }
            .thenByDescending { it.createdAt }
            .thenBy { entry ->
                when (entry) {
                    is AccountLedgerEntryUiModel.TransactionEntry -> entry.item.id
                    is AccountLedgerEntryUiModel.OpeningBalanceEntry -> entry.id
                }
            }
}
