package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.ui.ltrIsolate
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField

@Composable
internal fun TransactionRateSection(
    isCrossCurrencyTransfer: Boolean,
    showReportingRate: Boolean,
    sourceAccount: AccountUiModel?,
    destinationAccount: AccountUiModel?,
    selectedAccount: AccountUiModel?,
    receivedAmountText: String,
    transferRateText: String,
    reportingRateText: String,
    isAmountControlEnabled: Boolean,
    effectiveNumericTarget: NumericInputTarget,
    isNoteFocused: Boolean,
    receivedAmountError: String?,
    transferRateError: String?,
    reportingRateError: String?,
    onSelectNumericTarget: (NumericInputTarget) -> Unit,
    onFieldPositioned: (TransactionFormField, LayoutCoordinates) -> Unit
) {
    if (isCrossCurrencyTransfer && sourceAccount != null && destinationAccount != null) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            NumericInputRowCard(
                label = stringResource(
                    R.string.add_transaction_received_amount_label,
                    ltrIsolate(destinationAccount.currencyCode)
                ),
                value = receivedAmountText,
                prefix = destinationAccount.currencyCode,
                placeholder = "0.00",
                helperText = null,
                isActive = isAmountControlEnabled &&
                    effectiveNumericTarget == NumericInputTarget.RECEIVED_AMOUNT &&
                    !isNoteFocused,
                enabled = isAmountControlEnabled,
                error = receivedAmountError,
                errorTestTag = "transaction_received_amount_error",
                fieldTestTag = "transaction_received_amount",
                onClick = { onSelectNumericTarget(NumericInputTarget.RECEIVED_AMOUNT) },
                modifier = Modifier.onGloballyPositioned {
                    onFieldPositioned(TransactionFormField.RECEIVED_AMOUNT, it)
                }
            )
            NumericInputRowCard(
                label = stringResource(R.string.add_transaction_transfer_rate_label),
                value = transferRateText,
                prefix = null,
                placeholder = "0.00",
                helperText = ltrIsolate(
                    stringResource(
                        R.string.add_transaction_transfer_rate_helper,
                        sourceAccount.currencyCode,
                        destinationAccount.currencyCode
                    )
                ),
                isActive = isAmountControlEnabled &&
                    effectiveNumericTarget == NumericInputTarget.TRANSFER_RATE &&
                    !isNoteFocused,
                enabled = isAmountControlEnabled,
                error = transferRateError,
                errorTestTag = "transaction_transfer_rate_error",
                fieldTestTag = "transaction_transfer_rate",
                onClick = { onSelectNumericTarget(NumericInputTarget.TRANSFER_RATE) },
                modifier = Modifier.onGloballyPositioned {
                    onFieldPositioned(TransactionFormField.TRANSFER_RATE, it)
                }
            )
        }
    } else if (showReportingRate && selectedAccount != null) {
        NumericInputRowCard(
            label = stringResource(R.string.add_transaction_reporting_rate_label),
            value = reportingRateText,
            prefix = null,
            placeholder = "0.00",
            helperText = ltrIsolate(
                stringResource(
                    R.string.add_transaction_reporting_rate_helper,
                    selectedAccount.currencyCode
                )
            ),
            isActive = isAmountControlEnabled &&
                effectiveNumericTarget == NumericInputTarget.REPORTING_RATE &&
                !isNoteFocused,
            enabled = isAmountControlEnabled,
            error = reportingRateError,
            errorTestTag = "transaction_reporting_rate_error",
            fieldTestTag = "transaction_reporting_rate",
            onClick = { onSelectNumericTarget(NumericInputTarget.REPORTING_RATE) },
            modifier = Modifier.onGloballyPositioned {
                onFieldPositioned(TransactionFormField.REPORTING_RATE, it)
            }
        )
    }
}
