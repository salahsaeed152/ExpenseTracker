package com.ward.expensetracker.feature.transactions.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveActiveAccountsUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.toUiModel as accountToUiModel
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveActiveCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.*
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransactionUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormInput
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormMapper
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormMappingResult
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.toUiModel as categoryToUiModel
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class AddTransactionViewModel @Inject constructor(
    private val observeActiveAccountsUseCase: ObserveActiveAccountsUseCase,
    private val observeActiveCategoriesUseCase: ObserveActiveCategoriesUseCase,
    private val createTransactionUseCase: CreateTransactionUseCase
) : ViewModel() {
    private val submissionLock = Any()
    private val _uiState = MutableStateFlow(AddTransactionUiState())
    val uiState: StateFlow<AddTransactionUiState> = _uiState.asStateFlow()

    private var activeAccounts: List<Account> = emptyList()
    private var activeCategories: List<Category> = emptyList()
    private var accountObservationJob: Job? = null
    private var categoryObservationJob: Job? = null

    init {
        retryAccountsObservation()
        retryCategoriesObservation()
    }

    fun selectType(type: TransactionFormType?) {
        updateForm { current ->
            if (current.type == type) return@updateForm current

            val sourceId = if (type.usesSource()) current.sourceAccountId else null
            val destinationId = if (type.usesDestination()) current.destinationAccountId else null
            val category = current.categoryId?.let { id -> activeCategories.firstOrNull { it.id == id } }
            val keepCategory = category != null && type.accepts(category.type)
            val beforeCurrency = amountCurrency(current.type, current.sourceAccountId, current.destinationAccountId)
            val afterCurrency = amountCurrency(type, sourceId, destinationId)
            val sameAmountCurrency = beforeCurrency == afterCurrency ||
                (beforeCurrency == null && afterCurrency == null)

            current.copy(
                type = type,
                sourceAccountId = sourceId,
                destinationAccountId = destinationId,
                categoryId = if (keepCategory) current.categoryId else null,
                amountText = current.amountText,
                receivedAmountText = if (type == TransactionFormType.TRANSFER) {
                    current.receivedAmountText.takeIf { transferIsCrossCurrency(sourceId, destinationId) }.orEmpty()
                } else {
                    ""
                },
                reportingRateText = if (type == TransactionFormType.INCOME || type == TransactionFormType.EXPENSE) {
                    current.reportingRateText.takeIf { sameAmountCurrency }.orEmpty()
                } else {
                    ""
                },
                transferRateText = if (
                    type == TransactionFormType.TRANSFER && transferIsCrossCurrency(sourceId, destinationId)
                ) current.transferRateText.takeIf { sameAmountCurrency }.orEmpty() else ""
            )
        }
    }

    fun updateAmount(text: String) = updateForm { current ->
        if (!canEnterAmount(current)) current else current.copy(amountText = text)
    }

    fun updateReceivedAmount(text: String) = updateForm { current ->
        if (!canEnterAmount(current)) current else current.copy(receivedAmountText = text)
    }

    fun updateReportingRate(text: String) = updateForm { current ->
        if (!canEnterAmount(current)) current else current.copy(reportingRateText = text)
    }

    fun updateTransferRate(text: String) = updateForm { current ->
        if (!canEnterAmount(current)) current else current.copy(transferRateText = text)
    }

    fun updateNote(text: String) = updateForm { it.copy(noteText = text) }

    fun selectSourceAccount(id: String?) {
        updateForm { current ->
            if (current.sourceAccountId == id) return@updateForm current
            if (id == null) return@updateForm clearSourceSelection(current)

            val selected = activeAccounts.firstOrNull { it.id == id } ?: return@updateForm current
            val previous = activeAccounts.firstOrNull { it.id == current.sourceAccountId }
            val currencyChanged = previous != null && previous.currency != selected.currency
            val firstCurrencySelection = previous == null
            val sameTransferCurrency =
                selected.currency == activeAccounts.firstOrNull { it.id == current.destinationAccountId }?.currency
            current.copy(
                sourceAccountId = id,
                reportingRateText = if (
                    current.type == TransactionFormType.EXPENSE &&
                    (currencyChanged || (firstCurrencySelection && current.reportingRateText.isNotEmpty()))
                ) "" else current.reportingRateText,
                transferRateText = if (
                    current.type == TransactionFormType.TRANSFER &&
                    (currencyChanged || (firstCurrencySelection && current.transferRateText.isNotEmpty()))
                ) "" else current.transferRateText,
                receivedAmountText = if (
                    (currencyChanged || firstCurrencySelection) &&
                    current.type == TransactionFormType.TRANSFER &&
                    sameTransferCurrency
                ) "" else current.receivedAmountText
            )
        }
    }

    fun selectDestinationAccount(id: String?) {
        updateForm { current ->
            if (current.destinationAccountId == id) return@updateForm current
            if (id == null) return@updateForm clearDestinationSelection(current)

            val selected = activeAccounts.firstOrNull { it.id == id } ?: return@updateForm current
            val previous = activeAccounts.firstOrNull { it.id == current.destinationAccountId }
            val currencyChanged = previous != null && previous.currency != selected.currency
            val firstCurrencySelection = previous == null
            current.copy(
                destinationAccountId = id,
                reportingRateText = if (
                    current.type == TransactionFormType.INCOME &&
                    (currencyChanged || (firstCurrencySelection && current.reportingRateText.isNotEmpty()))
                ) "" else current.reportingRateText,
                receivedAmountText = if (
                    current.type == TransactionFormType.TRANSFER &&
                    (currencyChanged || (firstCurrencySelection && current.receivedAmountText.isNotEmpty()))
                ) "" else current.receivedAmountText,
                transferRateText = if (
                    current.type == TransactionFormType.TRANSFER &&
                    (currencyChanged || (firstCurrencySelection && current.transferRateText.isNotEmpty()))
                ) "" else current.transferRateText
            )
        }
    }

    fun selectCategory(id: String?) {
        updateForm { it.copy(categoryId = id) }
    }

    fun retryAccountsObservation() {
        accountObservationJob?.cancel()
        _uiState.update { it.copy(isLoadingAccounts = true, accountsObservationError = null) }
        accountObservationJob = viewModelScope.launch {
            observeActiveAccountsUseCase()
                .onEach(::onAccountsChanged)
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    _uiState.update {
                        it.copy(
                            isLoadingAccounts = false,
                            accountsObservationError = AddTransactionObservationError.Unexpected
                        )
                    }
                }
                .collect { }
        }
    }

    fun retryCategoriesObservation() {
        categoryObservationJob?.cancel()
        _uiState.update { it.copy(isLoadingCategories = true, categoriesObservationError = null) }
        categoryObservationJob = viewModelScope.launch {
            observeActiveCategoriesUseCase()
                .onEach(::onCategoriesChanged)
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    _uiState.update {
                        it.copy(
                            isLoadingCategories = false,
                            categoriesObservationError = AddTransactionObservationError.Unexpected
                        )
                    }
                }
                .collect { }
        }
    }

    fun submit(onSuccess: () -> Unit = {}) {
        val accepted = synchronized(submissionLock) {
            if (_uiState.value.isSubmitting) {
                false
            } else {
                _uiState.update {
                    it.copy(
                        isSubmitting = true,
                        validationError = null,
                        submissionError = null
                    )
                }
                true
            }
        }
        if (!accepted) return

        val submissionJob = viewModelScope.launch {
            val form = _uiState.value.form
            val input = TransactionFormInput(
                type = form.type,
                amountText = form.amountText,
                receivedAmountText = form.receivedAmountText,
                reportingRateText = form.reportingRateText,
                transferRateText = form.transferRateText,
                note = form.noteText,
                sourceAccount = activeAccounts.firstOrNull { it.id == form.sourceAccountId },
                destinationAccount = activeAccounts.firstOrNull { it.id == form.destinationAccountId },
                category = activeCategories.firstOrNull { it.id == form.categoryId },
                submissionId = UUID.randomUUID(),
                submittedAt = Instant.now()
            )

            val transaction = when (val result = TransactionFormMapper.map(input)) {
                is TransactionFormMappingResult.Success -> result.transaction
                is TransactionFormMappingResult.Failure -> {
                    _uiState.update { it.copy(validationError = result.error) }
                    return@launch
                }
            }

            try {
                createTransactionUseCase(transaction)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                _uiState.update { it.copy(submissionError = failure.toSubmissionError()) }
                return@launch
            }

            _uiState.update {
                it.copy(
                    form = AddTransactionFormState(),
                    validationError = null,
                    submissionError = null
                )
            }
            // Callback failures are not persistence failures and must not be mapped as such.
            onSuccess()
        }
        submissionJob.invokeOnCompletion {
            synchronized(submissionLock) {
                _uiState.update { it.copy(isSubmitting = false) }
            }
        }
    }

    fun clearValidationError() {
        _uiState.update { it.copy(validationError = null) }
    }

    fun clearSubmissionError() {
        _uiState.update { it.copy(submissionError = null) }
    }

    fun clearAccountsObservationError() {
        _uiState.update { it.copy(accountsObservationError = null) }
    }

    fun clearCategoriesObservationError() {
        _uiState.update { it.copy(categoriesObservationError = null) }
    }

    private fun onAccountsChanged(accounts: List<Account>) {
        val eligibleAccounts = accounts.filter { it.archivedAt == null }
        val ids = eligibleAccounts.mapTo(hashSetOf()) { it.id }
        activeAccounts = eligibleAccounts
        _uiState.update { state ->
            var form = state.form
            if (form.type.usesSource() && form.sourceAccountId != null && form.sourceAccountId !in ids) {
                form = clearSourceSelection(form)
            }
            if (form.type.usesDestination() && form.destinationAccountId != null && form.destinationAccountId !in ids) {
                form = clearDestinationSelection(form)
            }
            state.copy(
                accounts = eligibleAccounts.map { it.accountToUiModel() },
                form = form,
                isLoadingAccounts = false,
                accountsObservationError = null
            )
        }
    }

    private fun onCategoriesChanged(categories: List<Category>) {
        activeCategories = categories
        _uiState.update { state ->
            val selected = state.form.categoryId
            val selectedCategory = categories.firstOrNull { it.id == selected }
            val validForType = selectedCategory != null && state.form.type.accepts(selectedCategory.type)
            state.copy(
                categories = categories.map { it.categoryToUiModel() },
                form = if (selected != null && !validForType) state.form.copy(categoryId = null) else state.form,
                isLoadingCategories = false,
                categoriesObservationError = null
            )
        }
    }

    private fun updateForm(transform: (AddTransactionFormState) -> AddTransactionFormState) {
        _uiState.update { state ->
            if (state.isSubmitting) state else state.copy(
                form = transform(state.form),
                validationError = null,
                submissionError = null
            )
        }
    }

    private fun clearSourceSelection(form: AddTransactionFormState): AddTransactionFormState = when (form.type) {
        TransactionFormType.INCOME -> form.copy(sourceAccountId = null)
        TransactionFormType.EXPENSE -> form.copy(
            sourceAccountId = null,
            amountText = "",
            reportingRateText = ""
        )
        TransactionFormType.TRANSFER -> form.copy(
            sourceAccountId = null,
            amountText = "",
            transferRateText = ""
        )
        null -> form.copy(sourceAccountId = null)
    }

    private fun clearDestinationSelection(form: AddTransactionFormState): AddTransactionFormState = when (form.type) {
        TransactionFormType.INCOME -> form.copy(
            destinationAccountId = null,
            amountText = "",
            reportingRateText = ""
        )
        TransactionFormType.EXPENSE -> form.copy(destinationAccountId = null)
        TransactionFormType.TRANSFER -> form.copy(
            destinationAccountId = null,
            receivedAmountText = "",
            transferRateText = ""
        )
        null -> form.copy(destinationAccountId = null)
    }

    private fun amountCurrency(
        type: TransactionFormType?,
        sourceId: String?,
        destinationId: String?
    ) = when (type) {
        TransactionFormType.INCOME -> activeAccounts.firstOrNull { it.id == destinationId }?.currency
        TransactionFormType.EXPENSE, TransactionFormType.TRANSFER ->
            activeAccounts.firstOrNull { it.id == sourceId }?.currency
        null -> null
    }

    private fun transferIsCrossCurrency(sourceId: String?, destinationId: String?): Boolean {
        val source = activeAccounts.firstOrNull { it.id == sourceId } ?: return false
        val destination = activeAccounts.firstOrNull { it.id == destinationId } ?: return false
        return source.currency != destination.currency
    }

    private fun TransactionFormType?.usesSource(): Boolean =
        this == TransactionFormType.EXPENSE || this == TransactionFormType.TRANSFER

    private fun canEnterAmount(form: AddTransactionFormState): Boolean {
        val hasSource = form.sourceAccountId != null &&
            activeAccounts.any { it.id == form.sourceAccountId && it.archivedAt == null }
        val hasDestination = form.destinationAccountId != null &&
            activeAccounts.any { it.id == form.destinationAccountId && it.archivedAt == null }
        return when (form.type) {
            TransactionFormType.EXPENSE -> hasSource
            TransactionFormType.INCOME -> hasDestination
            TransactionFormType.TRANSFER ->
                hasSource && hasDestination && form.sourceAccountId != form.destinationAccountId
            null -> false
        }
    }

    private fun TransactionFormType?.usesDestination(): Boolean =
        this == TransactionFormType.INCOME || this == TransactionFormType.TRANSFER

    private fun TransactionFormType?.accepts(categoryType: CategoryType): Boolean = when (this) {
        TransactionFormType.INCOME -> categoryType == CategoryType.INCOME
        TransactionFormType.EXPENSE -> categoryType == CategoryType.EXPENSE
        TransactionFormType.TRANSFER, null -> false
    }

    private fun Exception.toSubmissionError(): AddTransactionSubmissionError = when (this) {
        is TransactionAlreadyExistsException -> AddTransactionSubmissionError.DuplicateTransaction
        is ReferencedAccountNotFoundException -> AddTransactionSubmissionError.AccountNotFound
        is ReferencedAccountArchivedException -> AddTransactionSubmissionError.AccountArchived
        is TransactionAccountCurrencyMismatchException -> AddTransactionSubmissionError.AccountCurrencyMismatch
        is ReferencedCategoryNotFoundException -> AddTransactionSubmissionError.CategoryNotFound
        is ReferencedCategoryArchivedException -> AddTransactionSubmissionError.CategoryArchived
        is TransactionCategoryTypeMismatchException -> AddTransactionSubmissionError.CategoryTypeMismatch
        else -> AddTransactionSubmissionError.Unexpected
    }
}
