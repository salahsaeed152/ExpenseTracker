package com.ward.expensetracker.feature.home.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.domain.usecase.ObserveAccountBalancesUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllAccountsUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.toUiModel
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveAllCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveAllTransactionsUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.toMoneyUiModel
import dagger.hilt.android.lifecycle.HiltViewModel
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
    private val observeAllCategoriesUseCase: ObserveAllCategoriesUseCase,
    private val observeAccountBalancesUseCase: ObserveAccountBalancesUseCase
) : ViewModel() {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var allAccounts: List<Account> = emptyList()
    private var allTransactions: List<Transaction> = emptyList()
    private var allCategories: List<Category> = emptyList()
    private var balancesByAccountId: Map<String, Money> = emptyMap()
    private var totalsByCurrency: Map<Currency, Money> = emptyMap()

    private var accountsObserved = false
    private var transactionsObserved = false
    private var categoriesObserved = false
    private var balancesObserved = false

    private var accountsError = false
    private var transactionsError = false
    private var categoriesError = false
    private var balancesError = false
    private var errorDismissed = false
    private var categoryWarningDismissed = false
    private var balancesWarningDismissed = false

    private var accountsJob: Job? = null
    private var transactionsJob: Job? = null
    private var categoriesJob: Job? = null
    private var balancesJob: Job? = null

    init {
        startAccountsObservation()
        startTransactionsObservation()
        startCategoriesObservation()
        startBalancesObservation()
    }

    fun retry() {
        errorDismissed = false
        categoryWarningDismissed = false
        balancesWarningDismissed = false
        if (accountsError || accountsJob?.isActive != true) {
            startAccountsObservation()
        }
        if (transactionsError || transactionsJob?.isActive != true) {
            startTransactionsObservation()
        }
        if (categoriesError || categoriesJob?.isActive != true) {
            startCategoriesObservation()
        }
        if (balancesError || balancesJob?.isActive != true) {
            startBalancesObservation()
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

    fun dismissBalancesWarning() {
        balancesWarningDismissed = true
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
            observeAllCategoriesUseCase()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    categoriesError = true
                    categoryWarningDismissed = false
                    rebuildUiState()
                }
                .collect { categories ->
                    allCategories = categories
                    categoriesObserved = true
                    categoriesError = false
                    rebuildUiState()
                }
        }
    }

    private fun startBalancesObservation() {
        balancesJob?.cancel()
        balancesError = false
        balancesJob = viewModelScope.launch {
            observeAccountBalancesUseCase()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    balancesError = true
                    balancesWarningDismissed = false
                    rebuildUiState()
                }
                .collect { snapshot ->
                    balancesByAccountId = snapshot.balancesByAccountId
                    totalsByCurrency = snapshot.totalsByCurrency
                    balancesObserved = true
                    balancesError = false
                    rebuildUiState()
                }
        }
    }

    private fun rebuildUiState() {
        val accountsById = allAccounts.associateBy(Account::id)
        val categoriesById = allCategories.associateBy(Category::id)
        val activeAccounts = allAccounts
            .filter { it.archivedAt == null }
            .map { account ->
                val currentBalanceMoney = if (balancesObserved) {
                    balancesByAccountId[account.id]
                        ?.takeIf { it.currency == account.currency }
                } else {
                    null
                }
                val currentBalanceDisplay = currentBalanceMoney?.let(MoneyFormatter::format)
                account.toUiModel(
                    currentBalanceDisplay = currentBalanceDisplay,
                    hasOpeningBalance = false,
                    openingBalanceDisplay = null,
                    currentBalance = currentBalanceMoney?.toMoneyUiModel(),
                    openingBalance = null
                )
            }

        val currencyTotals = if (balancesObserved) {
            totalsByCurrency.entries.map { (currency, total) ->
                HomeCurrencyTotalUiModel(
                    currencyCode = currency.code,
                    totalDisplay = MoneyFormatter.format(total),
                    total = total.toMoneyUiModel()
                )
            }
        } else {
            emptyList()
        }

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
            currencyTotals = currencyTotals,
            recentTransactions = recentTransactions,
            isLoading = !allCoreResolved,
            hasObservedAccounts = accountsObserved,
            hasObservedTransactions = transactionsObserved,
            hasObservedBalances = balancesObserved,
            observationError = observationError,
            categoryLookupUnavailable = categoriesError && !categoryWarningDismissed,
            balancesUnavailable = balancesError && !balancesWarningDismissed
        )
    }

    private fun Transaction.toHomeItem(
        accountsById: Map<String, Account>,
        categoriesById: Map<String, Category>,
        categoriesObserved: Boolean
    ): HomeTransactionItemUiModel = when (this) {
        is IncomeTransaction -> {
            val resolvedCategory = categoryId?.let(categoriesById::get)
            val title = when {
                categoryId == null -> HomeTransactionTitle.IncomeDefault
                resolvedCategory != null -> HomeTransactionTitle.Resolved(resolvedCategory.name)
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
                occurredAt = occurredAt,
                categoryId = categoryId,
                primaryMoney = amount.toMoneyUiModel(),
                primaryPrefix = "+",
                secondaryMoney = null,
                isCategoryArchived = resolvedCategory?.archivedAt != null
            )
        }

        is ExpenseTransaction -> {
            val resolvedCategory = categoriesById[categoryId]
            val title = when {
                transferFeeForId != null -> HomeTransactionTitle.TransferFee
                resolvedCategory != null -> HomeTransactionTitle.Resolved(resolvedCategory.name)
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
                occurredAt = occurredAt,
                categoryId = categoryId,
                primaryMoney = amount.toMoneyUiModel(),
                primaryPrefix = "-",
                secondaryMoney = null,
                isCategoryArchived = transferFeeForId == null && resolvedCategory?.archivedAt != null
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
                occurredAt = occurredAt,
                primaryMoney = sentAmount.toMoneyUiModel(),
                primaryPrefix = "",
                secondaryMoney = if (isCrossCurrency) {
                    receivedAmount.toMoneyUiModel()
                } else {
                    null
                }
            )
        }
    }

    companion object {
        const val MAX_RECENT_TRANSACTIONS = 5

        internal fun formatMoney(money: Money, prefix: String = ""): String =
            MoneyFormatter.format(money, prefix)
    }
}
