package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ward.expensetracker.R
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionSubmissionError

internal fun TransactionFormValidationError.targetField(): TransactionFormField = when (this) {
    is TransactionFormValidationError.MissingRequiredField -> field
    is TransactionFormValidationError.InvalidDecimal -> field
    is TransactionFormValidationError.NonPositiveAmount -> field
    is TransactionFormValidationError.AmountRoundsToZero -> field
    is TransactionFormValidationError.AmountOverflow -> field
    is TransactionFormValidationError.InvalidRate -> field
    is TransactionFormValidationError.IrrelevantField -> field
    TransactionFormValidationError.SameAccountTransfer -> TransactionFormField.DESTINATION_ACCOUNT
    TransactionFormValidationError.FutureTimestamp,
    TransactionFormValidationError.InvalidLocalTimeGap -> TransactionFormField.OCCURRED_AT
    TransactionFormValidationError.NegativeTransferFee -> TransactionFormField.TRANSFER_FEE
    TransactionFormValidationError.InvalidFeeCategoryType -> TransactionFormField.TRANSFER_FEE_CATEGORY
}

internal fun TransactionFormValidationError?.hasInlineFieldError(
    type: TransactionFormType?,
    isCrossCurrencyTransfer: Boolean,
    showReportingRate: Boolean,
    sourceAccountCurrencyCode: String?
): Boolean {
    val isTransfer = type == TransactionFormType.TRANSFER
    return when (this?.targetField()) {
        null, TransactionFormField.TYPE -> false
        TransactionFormField.AMOUNT,
        TransactionFormField.OCCURRED_AT -> true
        TransactionFormField.SOURCE_ACCOUNT -> type != TransactionFormType.INCOME
        TransactionFormField.DESTINATION_ACCOUNT ->
            isTransfer || type == TransactionFormType.INCOME
        TransactionFormField.CATEGORY -> !isTransfer
        TransactionFormField.RECEIVED_AMOUNT,
        TransactionFormField.TRANSFER_RATE -> isCrossCurrencyTransfer
        TransactionFormField.REPORTING_RATE -> showReportingRate
        TransactionFormField.TRANSFER_FEE,
        TransactionFormField.TRANSFER_FEE_CATEGORY -> isTransfer
        TransactionFormField.TRANSFER_FEE_REPORTING_RATE ->
            isTransfer && sourceAccountCurrencyCode != null && sourceAccountCurrencyCode != "EGP"
    }
}

@Composable
internal fun TransactionFormValidationError?.fieldError(field: TransactionFormField): String? =
    if (this != null && this.targetField() == field) messageForUi() else null

@Composable
internal fun TransactionFormValidationError.messageForUi(): String = stringResource(
    when (this) {
        is TransactionFormValidationError.MissingRequiredField -> when (field) {
            TransactionFormField.TYPE -> R.string.add_transaction_validation_choose_type
            TransactionFormField.AMOUNT -> R.string.add_transaction_validation_enter_amount
            TransactionFormField.RECEIVED_AMOUNT ->
                R.string.add_transaction_validation_enter_received_amount
            TransactionFormField.REPORTING_RATE ->
                R.string.add_transaction_validation_enter_reporting_rate
            TransactionFormField.TRANSFER_RATE ->
                R.string.add_transaction_validation_enter_transfer_rate
            TransactionFormField.SOURCE_ACCOUNT ->
                R.string.add_transaction_validation_choose_source_account
            TransactionFormField.DESTINATION_ACCOUNT ->
                R.string.add_transaction_validation_choose_destination_account
            TransactionFormField.CATEGORY -> R.string.add_transaction_validation_choose_category
            TransactionFormField.OCCURRED_AT -> R.string.add_transaction_validation_enter_occurred_at
            TransactionFormField.TRANSFER_FEE -> R.string.add_transaction_validation_enter_transfer_fee
            TransactionFormField.TRANSFER_FEE_CATEGORY ->
                R.string.add_transaction_validation_choose_fee_category
            TransactionFormField.TRANSFER_FEE_REPORTING_RATE ->
                R.string.add_transaction_validation_enter_fee_reporting_rate
        }
        is TransactionFormValidationError.InvalidDecimal ->
            R.string.add_transaction_validation_invalid_decimal
        is TransactionFormValidationError.NonPositiveAmount ->
            R.string.add_transaction_validation_non_positive
        is TransactionFormValidationError.AmountRoundsToZero ->
            R.string.add_transaction_validation_rounds_to_zero
        is TransactionFormValidationError.AmountOverflow ->
            R.string.add_transaction_validation_overflow
        is TransactionFormValidationError.InvalidRate ->
            R.string.add_transaction_validation_invalid_rate
        is TransactionFormValidationError.IrrelevantField ->
            R.string.add_transaction_validation_irrelevant_field
        TransactionFormValidationError.SameAccountTransfer ->
            R.string.add_transaction_validation_same_account
        TransactionFormValidationError.FutureTimestamp ->
            R.string.add_transaction_validation_future_timestamp
        TransactionFormValidationError.InvalidLocalTimeGap ->
            R.string.add_transaction_validation_invalid_local_time_gap
        TransactionFormValidationError.NegativeTransferFee ->
            R.string.add_transaction_validation_negative_transfer_fee
        TransactionFormValidationError.InvalidFeeCategoryType ->
            R.string.add_transaction_validation_invalid_fee_category_type
    }
)

@Composable
internal fun AddTransactionSubmissionError.messageForUi(): String = stringResource(
    when (this) {
        AddTransactionSubmissionError.DuplicateTransaction ->
            R.string.add_transaction_error_duplicate
        AddTransactionSubmissionError.AccountNotFound ->
            R.string.add_transaction_error_account_not_found
        AddTransactionSubmissionError.AccountArchived ->
            R.string.add_transaction_error_account_archived
        AddTransactionSubmissionError.AccountCurrencyMismatch ->
            R.string.add_transaction_error_account_currency_mismatch
        AddTransactionSubmissionError.CategoryNotFound ->
            R.string.add_transaction_error_category_not_found
        AddTransactionSubmissionError.CategoryArchived ->
            R.string.add_transaction_error_category_archived
        AddTransactionSubmissionError.CategoryTypeMismatch ->
            R.string.add_transaction_error_category_type_mismatch
        AddTransactionSubmissionError.TransferFeeParentNotFound ->
            R.string.add_transaction_error_transfer_fee_parent_not_found
        AddTransactionSubmissionError.TransferFeeParentIsNotTransfer ->
            R.string.add_transaction_error_transfer_fee_parent_not_transfer
        AddTransactionSubmissionError.TransferFeeParentVoided ->
            R.string.add_transaction_error_transfer_fee_parent_voided
        AddTransactionSubmissionError.TransferFeeSourceAccountMismatch ->
            R.string.add_transaction_error_transfer_fee_source_account_mismatch
        AddTransactionSubmissionError.TransferFeeCurrencyMismatch ->
            R.string.add_transaction_error_transfer_fee_currency_mismatch
        AddTransactionSubmissionError.TransferFeeAlreadyExists ->
            R.string.add_transaction_error_transfer_fee_already_exists
        AddTransactionSubmissionError.TransferFeeParentMismatch ->
            R.string.add_transaction_error_transfer_fee_parent_mismatch
        AddTransactionSubmissionError.Unexpected ->
            R.string.add_transaction_error_submit_unexpected
    }
)
