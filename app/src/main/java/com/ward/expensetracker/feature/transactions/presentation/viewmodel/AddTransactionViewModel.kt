package com.ward.expensetracker.feature.transactions.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveActiveAccountsUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.toUiModel as accountToUiModel
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveActiveCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.*
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransactionUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransferWithFeeUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormInput
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormMapper
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormMappingResult
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.TransferFeeTextState
import com.ward.expensetracker.feature.transactions.presentation.model.toUiModel as categoryToUiModel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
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
    private val createTransactionUseCase: CreateTransactionUseCase,
    private val createTransferWithFeeUseCase: CreateTransferWithFeeUseCase
) : ViewModel() {
    internal var nowProvider: () -> Instant = Instant::now
    internal var zoneIdProvider: () -> ZoneId = ZoneId::systemDefault

    private val submissionLock = Any()
    private val _uiState = MutableStateFlow(AddTransactionUiState())
    val uiState: StateFlow<AddTransactionUiState> = _uiState.asStateFlow()

    private var activeAccounts: List<Account> = emptyList()
    private var activeCategories: List<Category> = emptyList()
    private var accountObservationJob: Job? = null
    private var categoryObservationJob: Job? = null

    init {
        syncDefaultDateTime()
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
            val isTransfer = type == TransactionFormType.TRANSFER

            current.copy(
                type = type,
                sourceAccountId = sourceId,
                destinationAccountId = destinationId,
                categoryId = if (keepCategory) current.categoryId else null,
                amountText = current.amountText,
                receivedAmountText = if (isTransfer) {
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
                    isTransfer && transferIsCrossCurrency(sourceId, destinationId)
                ) current.transferRateText.takeIf { sameAmountCurrency }.orEmpty() else "",
                transferFeeAmountText = if (isTransfer) current.transferFeeAmountText else "",
                transferFeeCategoryId = if (isTransfer) {
                    current.transferFeeCategoryId ?: defaultTransferFeeCategoryId()
                } else {
                    null
                },
                transferFeeReportingRateText = if (isTransfer) current.transferFeeReportingRateText else ""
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

    fun updateTransferFeeAmount(text: String) = updateForm { current ->
        if (current.type != TransactionFormType.TRANSFER || !canEnterAmount(current)) {
            current
        } else {
            val feeState = TransactionFormMapper.classifyTransferFeeText(text)
            val shouldClearReportingRate =
                feeState == TransferFeeTextState.EMPTY ||
                    feeState == TransferFeeTextState.EXACT_ZERO
            current.copy(
                transferFeeAmountText = text,
                transferFeeCategoryId = current.transferFeeCategoryId ?: defaultTransferFeeCategoryId(),
                transferFeeReportingRateText = if (shouldClearReportingRate) {
                    ""
                } else {
                    current.transferFeeReportingRateText
                }
            )
        }
    }

    fun selectTransferFeeCategory(id: String?) = updateForm { current ->
        if (current.type != TransactionFormType.TRANSFER || id == null) {
            return@updateForm current
        }
        val validExpenseCategory = activeCategories.any {
            it.id == id && it.type == CategoryType.EXPENSE && it.archivedAt == null
        }
        if (!validExpenseCategory) current else current.copy(transferFeeCategoryId = id)
    }

    fun updateTransferFeeReportingRate(text: String) = updateForm { current ->
        if (current.type != TransactionFormType.TRANSFER || !canEnterAmount(current)) {
            current
        } else {
            current.copy(transferFeeReportingRateText = text)
        }
    }

    fun copyTransferRateToFeeReportingRate() = updateForm { current ->
        if (current.type != TransactionFormType.TRANSFER || !canEnterAmount(current)) {
            return@updateForm current
        }
        val source = activeAccounts.firstOrNull { it.id == current.sourceAccountId }
            ?: return@updateForm current
        val destination = activeAccounts.firstOrNull { it.id == current.destinationAccountId }
            ?: return@updateForm current
        val canCopy = source.currency != com.ward.expensetracker.domain.model.Currency.EGP &&
            destination.currency == com.ward.expensetracker.domain.model.Currency.EGP &&
            current.transferRateText.isNotBlank()
        if (!canCopy) current else current.copy(transferFeeReportingRateText = current.transferRateText)
    }

    fun selectOccurredDate(date: LocalDate) = updateForm { current ->
        val fallbackTime = nowProvider()
            .atZone(zoneIdProvider())
            .toLocalTime()
            .withSecond(0)
            .withNano(0)
        current.copy(
            occurredDate = date,
            occurredTime = current.occurredTime ?: fallbackTime
        )
    }

    fun selectOccurredTime(time: LocalTime) = updateForm { current ->
        val fallbackDate = nowProvider().atZone(zoneIdProvider()).toLocalDate()
        current.copy(
            occurredDate = current.occurredDate ?: fallbackDate,
            occurredTime = time.withSecond(0).withNano(0)
        )
    }

    fun syncDefaultDateTime() {
        val nowZdt = nowProvider().atZone(zoneIdProvider())
        _uiState.update { state ->
            state.copy(
                defaultOccurredDate = nowZdt.toLocalDate(),
                defaultOccurredTime = nowZdt.toLocalTime().withSecond(0).withNano(0)
            )
        }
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
            val isSourceEgp = selected.currency == com.ward.expensetracker.domain.model.Currency.EGP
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
                ) "" else current.receivedAmountText,
                transferFeeReportingRateText = if (
                    current.type == TransactionFormType.TRANSFER &&
                    (currencyChanged || isSourceEgp ||
                        (firstCurrencySelection && current.transferFeeReportingRateText.isNotEmpty()))
                ) "" else current.transferFeeReportingRateText,
                transferFeeCategoryId = if (current.type == TransactionFormType.TRANSFER) {
                    current.transferFeeCategoryId ?: defaultTransferFeeCategoryId()
                } else {
                    current.transferFeeCategoryId
                }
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
            val submittedAt = nowProvider()
            val zoneId = zoneIdProvider()

            val isTransfer = form.type == TransactionFormType.TRANSFER
            val hasPositiveFee = isTransfer &&
                TransactionFormMapper.isPositiveDecimalText(form.transferFeeAmountText)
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
                submittedAt = submittedAt,
                occurredDate = form.occurredDate,
                occurredTime = form.occurredTime,
                zoneId = zoneId,
                transferFeeAmountText = if (isTransfer) form.transferFeeAmountText else null,
                transferFeeCategory = if (isTransfer) {
                    activeCategories.firstOrNull { it.id == form.transferFeeCategoryId }
                } else {
                    null
                },
                transferFeeReportingRateText = if (hasPositiveFee) {
                    form.transferFeeReportingRateText
                } else {
                    null
                }
            )

            val mappingResult = when (val result = TransactionFormMapper.map(input)) {
                is TransactionFormMappingResult.Success -> result
                is TransactionFormMappingResult.Failure -> {
                    _uiState.update { it.copy(validationError = result.error) }
                    return@launch
                }
            }

            try {
                if (mappingResult.transaction is TransferTransaction) {
                    createTransferWithFeeUseCase(
                        transfer = mappingResult.transaction,
                        fee = mappingResult.linkedTransferFee
                    )
                } else {
                    createTransactionUseCase(mappingResult.transaction)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                _uiState.update { it.copy(submissionError = failure.toSubmissionError()) }
                return@launch
            }

            val resetZdt = nowProvider().atZone(zoneIdProvider())
            _uiState.update {
                it.copy(
                    form = AddTransactionFormState(),
                    defaultOccurredDate = resetZdt.toLocalDate(),
                    defaultOccurredTime = resetZdt.toLocalTime().withSecond(0).withNano(0),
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
        val eligibleCategories = categories.filter { it.archivedAt == null }
        activeCategories = eligibleCategories
        _uiState.update { state ->
            val selected = state.form.categoryId
            val selectedCategory = eligibleCategories.firstOrNull { it.id == selected }
            val validForType = selectedCategory != null && state.form.type.accepts(selectedCategory.type)
            val currentFeeCategoryId = state.form.transferFeeCategoryId
            val feeCategoryValid = currentFeeCategoryId != null &&
                eligibleCategories.any {
                    it.id == currentFeeCategoryId && it.type == CategoryType.EXPENSE
                }
            val nextFeeCategoryId = when {
                state.form.type != TransactionFormType.TRANSFER -> null
                feeCategoryValid -> currentFeeCategoryId
                else -> defaultTransferFeeCategoryId()
            }
            state.copy(
                categories = eligibleCategories.map { it.categoryToUiModel() },
                form = state.form.copy(
                    categoryId = if (selected != null && !validForType) null else selected,
                    transferFeeCategoryId = nextFeeCategoryId
                ),
                isLoadingCategories = false,
                categoriesObservationError = null
            )
        }
    }

    private fun updateForm(transform: (AddTransactionFormState) -> AddTransactionFormState) {
        val nowZdt = nowProvider().atZone(zoneIdProvider())
        _uiState.update { state ->
            if (state.isSubmitting) state else state.copy(
                form = transform(state.form),
                defaultOccurredDate = nowZdt.toLocalDate(),
                defaultOccurredTime = nowZdt.toLocalTime().withSecond(0).withNano(0),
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
            transferRateText = "",
            transferFeeReportingRateText = ""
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

    private fun defaultTransferFeeCategoryId(): String? =
        activeCategories.firstOrNull {
            it.id == StarterCategoryDefinitions.EXPENSE_FEES_ID &&
                it.type == CategoryType.EXPENSE &&
                it.archivedAt == null
        }?.id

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
        is TransferFeeParentNotFoundException -> AddTransactionSubmissionError.TransferFeeParentNotFound
        is TransferFeeParentIsNotTransferException -> AddTransactionSubmissionError.TransferFeeParentIsNotTransfer
        is TransferFeeParentVoidedException -> AddTransactionSubmissionError.TransferFeeParentVoided
        is TransferFeeSourceAccountMismatchException -> AddTransactionSubmissionError.TransferFeeSourceAccountMismatch
        is TransferFeeCurrencyMismatchException -> AddTransactionSubmissionError.TransferFeeCurrencyMismatch
        is TransferFeeAlreadyExistsException -> AddTransactionSubmissionError.TransferFeeAlreadyExists
        is TransferFeeParentMismatchException -> AddTransactionSubmissionError.TransferFeeParentMismatch
        else -> AddTransactionSubmissionError.Unexpected
    }
}
