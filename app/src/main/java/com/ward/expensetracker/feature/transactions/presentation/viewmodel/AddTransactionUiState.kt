package com.ward.expensetracker.feature.transactions.presentation.viewmodel

import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import java.time.LocalDate
import java.time.LocalTime

data class AddTransactionFormState(
    val type: TransactionFormType? = TransactionFormType.EXPENSE,
    /** Major-unit amount text; for transfers this is the sent amount. */
    val amountText: String = "",
    val receivedAmountText: String = "",
    val reportingRateText: String = "",
    val transferRateText: String = "",
    val noteText: String = "",
    val sourceAccountId: String? = null,
    val destinationAccountId: String? = null,
    val categoryId: String? = null,
    /** Explicit local date selected by the user; null means use submission-time date. */
    val occurredDate: LocalDate? = null,
    /** Explicit local time selected by the user; null means use submission-time time. */
    val occurredTime: LocalTime? = null,
    val transferFeeAmountText: String = "",
    val transferFeeCategoryId: String? = null,
    val transferFeeReportingRateText: String = ""
)

enum class AmountEntryRequirement {
    READY,
    NO_ACTIVE_ACCOUNTS,
    SELECT_ACCOUNT,
    SELECT_SOURCE_ACCOUNT,
    SELECT_DESTINATION_ACCOUNT,
    SELECT_BOTH_TRANSFER_ACCOUNTS,
    SELECT_DIFFERENT_TRANSFER_ACCOUNTS
}

data class AddTransactionUiState(
    val form: AddTransactionFormState = AddTransactionFormState(),
    val defaultOccurredDate: LocalDate? = null,
    val defaultOccurredTime: LocalTime? = null,
    val accounts: List<AccountUiModel> = emptyList(),
    val categories: List<CategoryUiModel> = emptyList(),
    val isLoadingAccounts: Boolean = true,
    val isLoadingCategories: Boolean = true,
    val accountsObservationError: AddTransactionObservationError? = null,
    val categoriesObservationError: AddTransactionObservationError? = null,
    val isSubmitting: Boolean = false,
    val validationError: TransactionFormValidationError? = null,
    val submissionError: AddTransactionSubmissionError? = null
) {
    val availableCategories: List<CategoryUiModel>
        get() = when (form.type) {
            TransactionFormType.INCOME -> categories.filter { it.type == CategoryType.INCOME }
            TransactionFormType.EXPENSE -> categories.filter { it.type == CategoryType.EXPENSE }
            TransactionFormType.TRANSFER, null -> emptyList()
        }

    val availableExpenseCategories: List<CategoryUiModel>
        get() = categories.filter { it.type == CategoryType.EXPENSE }

    val amountEntryRequirement: AmountEntryRequirement
        get() {
            val activeIds = accounts.mapTo(hashSetOf()) { it.id }
            val hasSource = form.sourceAccountId != null && form.sourceAccountId in activeIds
            val hasDestination = form.destinationAccountId != null && form.destinationAccountId in activeIds

            return when (form.type) {
                TransactionFormType.EXPENSE -> when {
                    !isLoadingAccounts && accountsObservationError == null && accounts.isEmpty() ->
                        AmountEntryRequirement.NO_ACTIVE_ACCOUNTS
                    hasSource -> AmountEntryRequirement.READY
                    else -> AmountEntryRequirement.SELECT_ACCOUNT
                }
                TransactionFormType.INCOME -> when {
                    !isLoadingAccounts && accountsObservationError == null && accounts.isEmpty() ->
                        AmountEntryRequirement.NO_ACTIVE_ACCOUNTS
                    hasDestination -> AmountEntryRequirement.READY
                    else -> AmountEntryRequirement.SELECT_ACCOUNT
                }
                TransactionFormType.TRANSFER -> when {
                    !isLoadingAccounts && accountsObservationError == null && accounts.isEmpty() ->
                        AmountEntryRequirement.NO_ACTIVE_ACCOUNTS
                    !hasSource && !hasDestination -> AmountEntryRequirement.SELECT_BOTH_TRANSFER_ACCOUNTS
                    !hasSource -> AmountEntryRequirement.SELECT_SOURCE_ACCOUNT
                    !hasDestination -> AmountEntryRequirement.SELECT_DESTINATION_ACCOUNT
                    form.sourceAccountId == form.destinationAccountId ->
                        AmountEntryRequirement.SELECT_DIFFERENT_TRANSFER_ACCOUNTS
                    else -> AmountEntryRequirement.READY
                }
                null -> AmountEntryRequirement.SELECT_ACCOUNT
            }
        }

    val isAmountEntryEnabled: Boolean
        get() = amountEntryRequirement == AmountEntryRequirement.READY
}

sealed interface AddTransactionObservationError {
    data object Unexpected : AddTransactionObservationError
}

sealed interface AddTransactionSubmissionError {
    data object DuplicateTransaction : AddTransactionSubmissionError
    data object AccountNotFound : AddTransactionSubmissionError
    data object AccountArchived : AddTransactionSubmissionError
    data object AccountCurrencyMismatch : AddTransactionSubmissionError
    data object CategoryNotFound : AddTransactionSubmissionError
    data object CategoryArchived : AddTransactionSubmissionError
    data object CategoryTypeMismatch : AddTransactionSubmissionError
    data object TransferFeeParentNotFound : AddTransactionSubmissionError
    data object TransferFeeParentIsNotTransfer : AddTransactionSubmissionError
    data object TransferFeeParentVoided : AddTransactionSubmissionError
    data object TransferFeeSourceAccountMismatch : AddTransactionSubmissionError
    data object TransferFeeCurrencyMismatch : AddTransactionSubmissionError
    data object TransferFeeAlreadyExists : AddTransactionSubmissionError
    data object TransferFeeParentMismatch : AddTransactionSubmissionError
    data object Unexpected : AddTransactionSubmissionError
}

