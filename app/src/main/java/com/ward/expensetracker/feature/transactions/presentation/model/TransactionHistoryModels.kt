package com.ward.expensetracker.feature.transactions.presentation.model

import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.domain.usecase.LedgerCalculationSupport
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class TransactionHistoryTypeFilter {
    ALL,
    INCOME,
    EXPENSES,
    TRANSFERS
}

data class TransactionHistoryFilter(
    val type: TransactionHistoryTypeFilter = TransactionHistoryTypeFilter.ALL,
    val accountId: String? = null,
    val showVoided: Boolean = true
)

sealed interface TransactionHistoryTitle {
    data class Resolved(val text: String) : TransactionHistoryTitle
    data object IncomeDefault : TransactionHistoryTitle
    data object ExpenseDefault : TransactionHistoryTitle
    data object TransferDefault : TransactionHistoryTitle
    data object TransferFee : TransactionHistoryTitle
    data object UnavailableCategory : TransactionHistoryTitle
}

data class TransactionAccountRef(
    val id: String,
    val name: String?,
    val isArchived: Boolean
) {
    val isMissing: Boolean get() = name == null
}

data class TransactionCategoryRef(
    val id: String,
    val name: String,
    val isArchived: Boolean,
    val isMissing: Boolean
)

enum class AccountImpactDirection {
    INFLOW,
    OUTFLOW
}

data class TransactionAccountImpact(
    val direction: AccountImpactDirection,
    val amount: MoneyUiModel,
    val formattedDisplay: String
)

enum class TransferAccountPerspective {
    GLOBAL,
    OUTGOING,
    INCOMING
}

enum class LinkedTransferFeeStatus {
    ACTIVE,
    DIRECTLY_VOIDED,
    EXCLUDED_BY_VOIDED_PARENT
}

data class LinkedTransferFeeUiModel(
    val id: String,
    val amount: MoneyUiModel,
    val formattedAmount: String,
    val status: LinkedTransferFeeStatus
)

data class TransactionDateGroup(
    val date: LocalDate,
    val items: List<TransactionHistoryItemUiModel>
)

sealed interface TransactionHistoryItemUiModel {
    val id: String
    val occurredAt: Instant
    val createdAt: Instant
    val note: String?
    val title: TransactionHistoryTitle
    val isVoided: Boolean
    val voidedAt: Instant?
    val isExcludedByVoidedParentTransfer: Boolean
    val isExcludedFromCalculations: Boolean
    val primaryAmountDisplay: String
    val secondaryAmountDisplay: String?
    val accountImpact: TransactionAccountImpact?

    data class Income(
        override val id: String,
        override val occurredAt: Instant,
        override val createdAt: Instant,
        override val note: String?,
        override val title: TransactionHistoryTitle,
        override val isVoided: Boolean,
        override val voidedAt: Instant?,
        override val isExcludedByVoidedParentTransfer: Boolean,
        override val isExcludedFromCalculations: Boolean,
        override val primaryAmountDisplay: String,
        override val secondaryAmountDisplay: String? = null,
        override val accountImpact: TransactionAccountImpact?,
        val destinationAccount: TransactionAccountRef,
        val amount: MoneyUiModel,
        val category: TransactionCategoryRef?,
        val reportingRate: ReportingRateUiModel
    ) : TransactionHistoryItemUiModel

    data class Expense(
        override val id: String,
        override val occurredAt: Instant,
        override val createdAt: Instant,
        override val note: String?,
        override val title: TransactionHistoryTitle,
        override val isVoided: Boolean,
        override val voidedAt: Instant?,
        override val isExcludedByVoidedParentTransfer: Boolean,
        override val isExcludedFromCalculations: Boolean,
        override val primaryAmountDisplay: String,
        override val secondaryAmountDisplay: String? = null,
        override val accountImpact: TransactionAccountImpact?,
        val sourceAccount: TransactionAccountRef,
        val amount: MoneyUiModel,
        val category: TransactionCategoryRef?,
        val transferFeeForId: String?,
        val reportingRate: ReportingRateUiModel
    ) : TransactionHistoryItemUiModel {
        val isTransferFee: Boolean get() = transferFeeForId != null
    }

    data class Transfer(
        override val id: String,
        override val occurredAt: Instant,
        override val createdAt: Instant,
        override val note: String?,
        override val title: TransactionHistoryTitle,
        override val isVoided: Boolean,
        override val voidedAt: Instant?,
        override val isExcludedByVoidedParentTransfer: Boolean,
        override val isExcludedFromCalculations: Boolean,
        override val primaryAmountDisplay: String,
        override val secondaryAmountDisplay: String?,
        override val accountImpact: TransactionAccountImpact?,
        val sourceAccount: TransactionAccountRef,
        val destinationAccount: TransactionAccountRef,
        val sentAmount: MoneyUiModel,
        val receivedAmount: MoneyUiModel,
        val sentAmountDisplay: String,
        val receivedAmountDisplay: String,
        val isCrossCurrency: Boolean,
        val appliedRate: TransferRateUiModel?,
        val accountPerspective: TransferAccountPerspective,
        val linkedFee: LinkedTransferFeeUiModel? = null
    ) : TransactionHistoryItemUiModel
}

object TransactionHistoryMapper {
    const val UNAVAILABLE_CATEGORY_LABEL: String = "Unavailable category"

    fun findVoidedTransferIds(transactions: List<Transaction>): Set<String> =
        transactions
            .asSequence()
            .filter { it is TransferTransaction && it.voidedAt != null }
            .mapTo(mutableSetOf(), Transaction::id)

    /**
     * Maps and filters transactions for history or single-account ledger display.
     *
     * Voided parent transfer IDs and linked transfer-fee lookups are always computed
     * from the complete, unfiltered [transactions] list before applying [filter] so
     * linked fees remain flagged accurately even when type or account filters hide
     * either the parent transfer or the linked fee row.
     */
    fun map(
        transactions: List<Transaction>,
        accountsById: Map<String, Account>,
        categoriesById: Map<String, Category>,
        filter: TransactionHistoryFilter = TransactionHistoryFilter(),
        perspectiveAccountId: String? = null,
        categoriesObserved: Boolean = true
    ): List<TransactionHistoryItemUiModel> {
        if (transactions.isEmpty()) return emptyList()

        val voidedTransferIds = findVoidedTransferIds(transactions)
        val feesByParentTransferId = findFeesByParentTransferId(transactions)

        return transactions
            .asSequence()
            .filter { transaction -> matchesFilter(transaction, filter, voidedTransferIds) }
            .map { transaction ->
                mapItem(
                    transaction = transaction,
                    accountsById = accountsById,
                    categoriesById = categoriesById,
                    voidedTransferIds = voidedTransferIds,
                    feesByParentTransferId = feesByParentTransferId,
                    perspectiveAccountId = perspectiveAccountId,
                    categoriesObserved = categoriesObserved
                )
            }
            .toList()
    }

    fun groupByLocalDate(
        items: List<TransactionHistoryItemUiModel>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<TransactionDateGroup> {
        if (items.isEmpty()) return emptyList()
        val grouped = LinkedHashMap<LocalDate, MutableList<TransactionHistoryItemUiModel>>()
        for (item in items) {
            val localDate = item.occurredAt.atZone(zoneId).toLocalDate()
            grouped.getOrPut(localDate) { mutableListOf() }.add(item)
        }
        return grouped.entries.map { (date, dateItems) ->
            TransactionDateGroup(date = date, items = dateItems)
        }
    }

    private fun findFeesByParentTransferId(
        transactions: List<Transaction>
    ): Map<String, ExpenseTransaction> {
        val result = HashMap<String, ExpenseTransaction>()
        for (transaction in transactions) {
            if (transaction is ExpenseTransaction) {
                val parentTransferId = transaction.transferFeeForId ?: continue
                val previous = result.put(parentTransferId, transaction)
                if (previous != null) {
                    throw InconsistentTransferFeeException(
                        "Multiple transfer fees reference transfer '$parentTransferId' " +
                            "(existing fee '${previous.id}', duplicate fee '${transaction.id}')"
                    )
                }
            }
        }
        return result
    }

    private fun matchesFilter(
        transaction: Transaction,
        filter: TransactionHistoryFilter,
        voidedTransferIds: Set<String>
    ): Boolean {
        val matchesType = when (filter.type) {
            TransactionHistoryTypeFilter.ALL -> true
            TransactionHistoryTypeFilter.INCOME -> transaction is IncomeTransaction
            TransactionHistoryTypeFilter.EXPENSES -> transaction is ExpenseTransaction
            TransactionHistoryTypeFilter.TRANSFERS -> transaction is TransferTransaction
        }
        if (!matchesType) return false

        val accountId = filter.accountId
        if (accountId != null) {
            val matchesAccount = when (transaction) {
                is IncomeTransaction -> transaction.destinationAccountId == accountId
                is ExpenseTransaction -> transaction.sourceAccountId == accountId
                is TransferTransaction ->
                    transaction.sourceAccountId == accountId ||
                        transaction.destinationAccountId == accountId
            }
            if (!matchesAccount) return false
        }

        if (!filter.showVoided &&
            LedgerCalculationSupport.isExcludedFromCalculations(transaction, voidedTransferIds)
        ) {
            return false
        }

        return true
    }

    private fun mapItem(
        transaction: Transaction,
        accountsById: Map<String, Account>,
        categoriesById: Map<String, Category>,
        voidedTransferIds: Set<String>,
        feesByParentTransferId: Map<String, ExpenseTransaction>,
        perspectiveAccountId: String?,
        categoriesObserved: Boolean
    ): TransactionHistoryItemUiModel {
        val isVoided = transaction.voidedAt != null
        val isExcludedByVoidedParent =
            transaction is ExpenseTransaction && transaction.transferFeeForId in voidedTransferIds
        val isExcludedFromCalculations =
            LedgerCalculationSupport.isExcludedFromCalculations(transaction, voidedTransferIds)
        val normalizedNote = transaction.note?.trim()?.takeIf(String::isNotEmpty)

        return when (transaction) {
            is IncomeTransaction -> {
                val categoryRef = resolveCategory(
                    categoryId = transaction.categoryId,
                    categoriesById = categoriesById,
                    categoriesObserved = categoriesObserved
                )
                val title = when {
                    transaction.categoryId == null -> TransactionHistoryTitle.IncomeDefault
                    categoryRef == null -> TransactionHistoryTitle.IncomeDefault
                    categoryRef.isMissing -> TransactionHistoryTitle.UnavailableCategory
                    else -> TransactionHistoryTitle.Resolved(categoryRef.name)
                }
                val formattedAmount = MoneyFormatter.format(transaction.amount, prefix = "+")
                val amountUiModel = transaction.amount.toHistoryUiModel()
                val impact = if (perspectiveAccountId == transaction.destinationAccountId) {
                    TransactionAccountImpact(
                        direction = AccountImpactDirection.INFLOW,
                        amount = amountUiModel,
                        formattedDisplay = formattedAmount
                    )
                } else {
                    null
                }
                TransactionHistoryItemUiModel.Income(
                    id = transaction.id,
                    occurredAt = transaction.occurredAt,
                    createdAt = transaction.createdAt,
                    note = normalizedNote,
                    title = title,
                    isVoided = isVoided,
                    voidedAt = transaction.voidedAt,
                    isExcludedByVoidedParentTransfer = false,
                    isExcludedFromCalculations = isExcludedFromCalculations,
                    primaryAmountDisplay = formattedAmount,
                    accountImpact = impact,
                    destinationAccount = resolveAccount(transaction.destinationAccountId, accountsById),
                    amount = amountUiModel,
                    category = categoryRef,
                    reportingRate = transaction.reportingRate.toHistoryUiModel()
                )
            }

            is ExpenseTransaction -> {
                val categoryRef = resolveCategory(
                    categoryId = transaction.categoryId,
                    categoriesById = categoriesById,
                    categoriesObserved = categoriesObserved
                )
                val title = when {
                    transaction.transferFeeForId != null -> TransactionHistoryTitle.TransferFee
                    categoryRef == null -> TransactionHistoryTitle.ExpenseDefault
                    categoryRef.isMissing -> TransactionHistoryTitle.UnavailableCategory
                    else -> TransactionHistoryTitle.Resolved(categoryRef.name)
                }
                val formattedAmount = MoneyFormatter.format(transaction.amount, prefix = "-")
                val amountUiModel = transaction.amount.toHistoryUiModel()
                val impact = if (perspectiveAccountId == transaction.sourceAccountId) {
                    TransactionAccountImpact(
                        direction = AccountImpactDirection.OUTFLOW,
                        amount = amountUiModel,
                        formattedDisplay = formattedAmount
                    )
                } else {
                    null
                }
                TransactionHistoryItemUiModel.Expense(
                    id = transaction.id,
                    occurredAt = transaction.occurredAt,
                    createdAt = transaction.createdAt,
                    note = normalizedNote,
                    title = title,
                    isVoided = isVoided,
                    voidedAt = transaction.voidedAt,
                    isExcludedByVoidedParentTransfer = isExcludedByVoidedParent,
                    isExcludedFromCalculations = isExcludedFromCalculations,
                    primaryAmountDisplay = formattedAmount,
                    accountImpact = impact,
                    sourceAccount = resolveAccount(transaction.sourceAccountId, accountsById),
                    amount = amountUiModel,
                    category = categoryRef,
                    transferFeeForId = transaction.transferFeeForId,
                    reportingRate = transaction.reportingRate.toHistoryUiModel()
                )
            }

            is TransferTransaction -> {
                val isCrossCurrency = transaction.sentAmount.currency != transaction.receivedAmount.currency
                val sentUiModel = transaction.sentAmount.toHistoryUiModel()
                val receivedUiModel = transaction.receivedAmount.toHistoryUiModel()
                val sentNeutral = MoneyFormatter.format(transaction.sentAmount)
                val receivedNeutral = MoneyFormatter.format(transaction.receivedAmount)

                val perspective = when (perspectiveAccountId) {
                    transaction.sourceAccountId -> TransferAccountPerspective.OUTGOING
                    transaction.destinationAccountId -> TransferAccountPerspective.INCOMING
                    else -> TransferAccountPerspective.GLOBAL
                }

                val primaryAmountDisplay: String
                val secondaryAmountDisplay: String?
                val impact: TransactionAccountImpact?

                when (perspective) {
                    TransferAccountPerspective.OUTGOING -> {
                        val outgoingDisplay = MoneyFormatter.format(transaction.sentAmount, prefix = "-")
                        primaryAmountDisplay = outgoingDisplay
                        secondaryAmountDisplay = if (isCrossCurrency) receivedNeutral else null
                        impact = TransactionAccountImpact(
                            direction = AccountImpactDirection.OUTFLOW,
                            amount = sentUiModel,
                            formattedDisplay = outgoingDisplay
                        )
                    }

                    TransferAccountPerspective.INCOMING -> {
                        val incomingDisplay = MoneyFormatter.format(transaction.receivedAmount, prefix = "+")
                        primaryAmountDisplay = incomingDisplay
                        secondaryAmountDisplay = if (isCrossCurrency) sentNeutral else null
                        impact = TransactionAccountImpact(
                            direction = AccountImpactDirection.INFLOW,
                            amount = receivedUiModel,
                            formattedDisplay = incomingDisplay
                        )
                    }

                    TransferAccountPerspective.GLOBAL -> {
                        primaryAmountDisplay = sentNeutral
                        secondaryAmountDisplay = if (isCrossCurrency) receivedNeutral else null
                        impact = null
                    }
                }

                val linkedFee = feesByParentTransferId[transaction.id]?.let { fee ->
                    val status = when {
                        fee.voidedAt != null -> LinkedTransferFeeStatus.DIRECTLY_VOIDED
                        transaction.id in voidedTransferIds -> LinkedTransferFeeStatus.EXCLUDED_BY_VOIDED_PARENT
                        else -> LinkedTransferFeeStatus.ACTIVE
                    }
                    LinkedTransferFeeUiModel(
                        id = fee.id,
                        amount = fee.amount.toHistoryUiModel(),
                        formattedAmount = MoneyFormatter.format(fee.amount, prefix = "-"),
                        status = status
                    )
                }

                TransactionHistoryItemUiModel.Transfer(
                    id = transaction.id,
                    occurredAt = transaction.occurredAt,
                    createdAt = transaction.createdAt,
                    note = normalizedNote,
                    title = TransactionHistoryTitle.TransferDefault,
                    isVoided = isVoided,
                    voidedAt = transaction.voidedAt,
                    isExcludedByVoidedParentTransfer = false,
                    isExcludedFromCalculations = isExcludedFromCalculations,
                    primaryAmountDisplay = primaryAmountDisplay,
                    secondaryAmountDisplay = secondaryAmountDisplay,
                    accountImpact = impact,
                    sourceAccount = resolveAccount(transaction.sourceAccountId, accountsById),
                    destinationAccount = resolveAccount(transaction.destinationAccountId, accountsById),
                    sentAmount = sentUiModel,
                    receivedAmount = receivedUiModel,
                    sentAmountDisplay = sentNeutral,
                    receivedAmountDisplay = receivedNeutral,
                    isCrossCurrency = isCrossCurrency,
                    appliedRate = transaction.appliedRate?.toHistoryUiModel(),
                    accountPerspective = perspective,
                    linkedFee = linkedFee
                )
            }
        }
    }

    private fun resolveAccount(
        accountId: String,
        accountsById: Map<String, Account>
    ): TransactionAccountRef {
        val account = accountsById[accountId]
        return TransactionAccountRef(
            id = accountId,
            name = account?.name,
            isArchived = account?.archivedAt != null
        )
    }

    private fun resolveCategory(
        categoryId: String?,
        categoriesById: Map<String, Category>,
        categoriesObserved: Boolean
    ): TransactionCategoryRef? {
        if (categoryId == null) return null
        val category = categoriesById[categoryId]
        if (category != null) {
            return TransactionCategoryRef(
                id = categoryId,
                name = category.name,
                isArchived = category.archivedAt != null,
                isMissing = false
            )
        }
        if (!categoriesObserved) return null
        return TransactionCategoryRef(
            id = categoryId,
            name = UNAVAILABLE_CATEGORY_LABEL,
            isArchived = false,
            isMissing = true
        )
    }

    private fun Money.toHistoryUiModel() = MoneyUiModel(minorUnits = minorUnits, currency = currency)

    private fun ReportingRateSnapshot.toHistoryUiModel() = ReportingRateUiModel(
        currency = currency,
        egpPerUnit = egpPerUnit,
        recordedAt = recordedAt
    )

    private fun TransferRateSnapshot.toHistoryUiModel() = TransferRateUiModel(
        fromCurrency = fromCurrency,
        toCurrency = toCurrency,
        toPerFrom = toPerFrom,
        appliedAt = appliedAt
    )
}
