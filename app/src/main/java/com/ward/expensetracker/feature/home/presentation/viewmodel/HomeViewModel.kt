package com.ward.expensetracker.feature.home.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllAccountsUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.toUiModel
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveActiveCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveAllTransactionsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val observeAllAccountsUseCase: ObserveAllAccountsUseCase,
    private val observeAllTransactionsUseCase: ObserveAllTransactionsUseCase,
    private val observeActiveCategoriesUseCase: ObserveActiveCategoriesUseCase
) : ViewModel() {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var allAccounts: List<Account> = emptyList()
    private var allTransactions: List<Transaction> = emptyList()
    private var activeCategories: List<Category> = emptyList()

    private var accountsObserved = false
    private var transactionsObserved = false
    private var categoriesObserved = false

    private var accountsError = false
    private var transactionsError = false
    private var categoriesError = false
    private var errorDismissed = false
    private var categoryWarningDismissed = false

    private var accountsJob: Job? = null
    private var transactionsJob: Job? = null
    private var categoriesJob: Job? = null

    init {
        startAccountsObservation()
        startTransactionsObservation()
        startCategoriesObservation()
    }

    fun retry() {
        errorDismissed = false
        categoryWarningDismissed = false
        if (accountsError || accountsJob?.isActive != true) {
            startAccountsObservation()
        }
        if (transactionsError || transactionsJob?.isActive != true) {
            startTransactionsObservation()
        }
        if (categoriesError || categoriesJob?.isActive != true) {
            startCategoriesObservation()
        }
        rebuildUiState()
    }

    fun dismissError() {
        errorDismissed = true
        rebuildUiState()
    }

    fun dismissCategoryWarning() {
        categoryWarningDismissed = true
        rebuildUiState()
    }

    private fun startAccountsObservation() {
        accountsJob?.cancel()
        accountsError = false
        accountsJob = viewModelScope.launch {
            observeAllAccountsUseCase()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    accountsError = true
                    errorDismissed = false
                    rebuildUiState()
                }
                .collect { accounts ->
                    allAccounts = accounts
                    accountsObserved = true
                    accountsError = false
                    rebuildUiState()
                }
        }
    }

    private fun startTransactionsObservation() {
        transactionsJob?.cancel()
        transactionsError = false
        transactionsJob = viewModelScope.launch {
            observeAllTransactionsUseCase()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    transactionsError = true
                    errorDismissed = false
                    rebuildUiState()
                }
                .collect { transactions ->
                    allTransactions = transactions
                    transactionsObserved = true
                    transactionsError = false
                    rebuildUiState()
                }
        }
    }

    private fun startCategoriesObservation() {
        categoriesJob?.cancel()
        categoriesError = false
        categoriesJob = viewModelScope.launch {
            observeActiveCategoriesUseCase()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    categoriesError = true
                    categoryWarningDismissed = false
                    rebuildUiState()
                }
                .collect { categories ->
                    activeCategories = categories
                    categoriesObserved = true
                    categoriesError = false
                    rebuildUiState()
                }
        }
    }

    private fun rebuildUiState() {
        val accountsById = allAccounts.associateBy(Account::id)
        val categoriesById = activeCategories.associateBy(Category::id)
        val activeAccounts = allAccounts
            .filter { it.archivedAt == null }
            .map(Account::toUiModel)

        val voidedTransferIds = allTransactions
            .filter { it is TransferTransaction && it.voidedAt != null }
            .mapTo(mutableSetOf()) { it.id }

        val recentTransactions = allTransactions
            .asSequence()
            .filter { transaction ->
                transaction.voidedAt == null &&
                    !(transaction is ExpenseTransaction && transaction.transferFeeForId in voidedTransferIds)
            }
            .take(MAX_RECENT_TRANSACTIONS)
            .map { transaction ->
                transaction.toHomeItem(
                    accountsById = accountsById,
                    categoriesById = categoriesById,
                    categoriesObserved = categoriesObserved
                )
            }
            .toList()

        val observationError = when {
            errorDismissed -> null
            accountsError && transactionsError -> HomeObservationError.ALL
            accountsError -> HomeObservationError.ACCOUNTS
            transactionsError -> HomeObservationError.TRANSACTIONS
            else -> null
        }

        val allCoreResolved = (accountsObserved || accountsError) &&
            (transactionsObserved || transactionsError)

        _uiState.value = HomeUiState(
            activeAccounts = activeAccounts,
            recentTransactions = recentTransactions,
            isLoading = !allCoreResolved,
            hasObservedAccounts = accountsObserved,
            hasObservedTransactions = transactionsObserved,
            observationError = observationError,
            categoryLookupUnavailable = categoriesError && !categoryWarningDismissed
        )
    }

    private fun Transaction.toHomeItem(
        accountsById: Map<String, Account>,
        categoriesById: Map<String, Category>,
        categoriesObserved: Boolean
    ): HomeTransactionItemUiModel = when (this) {
        is IncomeTransaction -> {
            val title = when {
                categoryId == null -> HomeTransactionTitle.IncomeDefault
                categoriesById.containsKey(categoryId) ->
                    HomeTransactionTitle.Resolved(categoriesById.getValue(categoryId).name)
                categoriesObserved -> HomeTransactionTitle.UnavailableCategory
                else -> HomeTransactionTitle.IncomeDefault
            }
            HomeTransactionItemUiModel(
                id = id,
                type = HomeTransactionType.INCOME,
                title = title,
                accountLabel = HomeTransactionAccountLabel.Single(
                    accountName = accountsById[destinationAccountId]?.name.orEmpty()
                ),
                amountDisplay = formatMoney(amount, prefix = "+"),
                note = note?.trim()?.takeIf(String::isNotEmpty),
                occurredAt = occurredAt
            )
        }

        is ExpenseTransaction -> {
            val title = when {
                transferFeeForId != null -> HomeTransactionTitle.TransferFee
                categoriesById.containsKey(categoryId) ->
                    HomeTransactionTitle.Resolved(categoriesById.getValue(categoryId).name)
                categoriesObserved -> HomeTransactionTitle.UnavailableCategory
                else -> HomeTransactionTitle.ExpenseDefault
            }
            HomeTransactionItemUiModel(
                id = id,
                type = HomeTransactionType.EXPENSE,
                title = title,
                accountLabel = HomeTransactionAccountLabel.Single(
                    accountName = accountsById[sourceAccountId]?.name.orEmpty()
                ),
                amountDisplay = formatMoney(amount, prefix = "-"),
                note = note?.trim()?.takeIf(String::isNotEmpty),
                occurredAt = occurredAt
            )
        }

        is TransferTransaction -> {
            val isCrossCurrency = sentAmount.currency != receivedAmount.currency
            HomeTransactionItemUiModel(
                id = id,
                type = HomeTransactionType.TRANSFER,
                title = HomeTransactionTitle.TransferDefault,
                accountLabel = HomeTransactionAccountLabel.Transfer(
                    sourceAccountName = accountsById[sourceAccountId]?.name.orEmpty(),
                    destinationAccountName = accountsById[destinationAccountId]?.name.orEmpty()
                ),
                amountDisplay = formatMoney(sentAmount),
                secondaryAmountDisplay = if (isCrossCurrency) {
                    formatMoney(receivedAmount)
                } else {
                    null
                },
                note = note?.trim()?.takeIf(String::isNotEmpty),
                occurredAt = occurredAt
            )
        }
    }

    companion object {
        const val MAX_RECENT_TRANSACTIONS = 5

        internal fun formatMoney(money: Money, prefix: String = ""): String {
            val decimal = BigDecimal.valueOf(money.minorUnits, money.currency.minorUnitDigits)
            val pattern = if (money.currency.minorUnitDigits > 0) {
                "#,##0.${"0".repeat(money.currency.minorUnitDigits)}"
            } else {
                "#,##0"
            }
            val formatter = DecimalFormat(pattern, DecimalFormatSymbols(Locale.ROOT))
            return "$prefix${formatter.format(decimal)} ${money.currency.code}"
        }
    }
}
