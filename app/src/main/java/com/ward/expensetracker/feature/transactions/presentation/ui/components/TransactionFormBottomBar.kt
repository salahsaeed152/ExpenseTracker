package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ward.expensetracker.R
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionFormState
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionSubmissionError

private const val AMOUNT_MAX_DECIMAL_PLACES = 2
private const val RATE_MAX_DECIMAL_PLACES = 8

@Composable
internal fun TransactionFormBottomBar(
    form: AddTransactionFormState,
    destinationCurrencyCode: String?,
    isCrossCurrencyTransfer: Boolean,
    effectiveNumericTarget: NumericInputTarget,
    isNoteFocused: Boolean,
    isFormEditable: Boolean,
    isAmountControlEnabled: Boolean,
    isSubmitting: Boolean,
    hasInlineFieldError: Boolean,
    validationError: TransactionFormValidationError?,
    submissionError: AddTransactionSubmissionError?,
    onClearValidationError: () -> Unit,
    onClearSubmissionError: () -> Unit,
    onAmountChanged: (String) -> Unit,
    onReceivedAmountChanged: (String) -> Unit,
    onTransferRateChanged: (String) -> Unit,
    onReportingRateChanged: (String) -> Unit,
    onTransferFeeAmountChanged: (String) -> Unit,
    onTransferFeeReportingRateChanged: (String) -> Unit,
    onSaveClick: () -> Unit
) {
    val savingCd = stringResource(R.string.add_transaction_saving_cd)
    val activeTargetLabel = activeNumericTargetLabel(
        target = effectiveNumericTarget,
        isCrossCurrencyTransfer = isCrossCurrencyTransfer,
        destinationCurrencyCode = destinationCurrencyCode
    )
    val keypadTargetStateDescription = stringResource(
        R.string.add_transaction_keypad_target_state,
        activeTargetLabel
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!hasInlineFieldError) {
            validationError?.let { error ->
                TransactionFormErrorBanner(
                    text = error.messageForUi(),
                    enabled = isFormEditable,
                    onDismiss = onClearValidationError,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        submissionError?.let { error ->
            TransactionFormErrorBanner(
                text = error.messageForUi(),
                enabled = isFormEditable,
                onDismiss = onClearSubmissionError,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (!isNoteFocused) {
            NumericKeypad(
                enabled = isAmountControlEnabled,
                activeTargetStateDescription = keypadTargetStateDescription,
                onKeyPressed = { key ->
                    if (!isAmountControlEnabled) return@NumericKeypad
                    applyKeypadKeyToActiveTarget(
                        target = effectiveNumericTarget,
                        key = key,
                        form = form,
                        onAmountChanged = onAmountChanged,
                        onReceivedAmountChanged = onReceivedAmountChanged,
                        onTransferRateChanged = onTransferRateChanged,
                        onReportingRateChanged = onReportingRateChanged,
                        onTransferFeeAmountChanged = onTransferFeeAmountChanged,
                        onTransferFeeReportingRateChanged = onTransferFeeReportingRateChanged
                    )
                }
            )
        }

        Button(
            onClick = onSaveClick,
            enabled = isFormEditable,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("save_transaction")
                .height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(20.dp)
                        .semantics { contentDescription = savingCd },
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.add_transaction_action_saving),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "✓",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clearAndSetSemantics {}
                    )
                    Text(
                        text = stringResource(R.string.add_transaction_action_save),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun activeNumericTargetLabel(
    target: NumericInputTarget,
    isCrossCurrencyTransfer: Boolean,
    destinationCurrencyCode: String?
): String = when (target) {
    NumericInputTarget.AMOUNT -> stringResource(
        if (isCrossCurrencyTransfer) {
            R.string.add_transaction_sent_amount_label
        } else {
            R.string.add_transaction_amount_label
        }
    )
    NumericInputTarget.RECEIVED_AMOUNT -> stringResource(
        R.string.add_transaction_received_amount_label,
        destinationCurrencyCode.orEmpty()
    )
    NumericInputTarget.TRANSFER_RATE ->
        stringResource(R.string.add_transaction_transfer_rate_label)
    NumericInputTarget.REPORTING_RATE ->
        stringResource(R.string.add_transaction_reporting_rate_label)
    NumericInputTarget.TRANSFER_FEE_AMOUNT ->
        stringResource(R.string.add_transaction_transfer_fee_amount_label)
    NumericInputTarget.TRANSFER_FEE_REPORTING_RATE ->
        stringResource(R.string.add_transaction_transfer_fee_reporting_rate_label)
}.let(::stripBidiIsolateControls).trim()

internal fun applyKeypadKeyToActiveTarget(
    target: NumericInputTarget,
    key: NumericKeypadKey,
    form: AddTransactionFormState,
    onAmountChanged: (String) -> Unit,
    onReceivedAmountChanged: (String) -> Unit,
    onTransferRateChanged: (String) -> Unit,
    onReportingRateChanged: (String) -> Unit,
    onTransferFeeAmountChanged: (String) -> Unit,
    onTransferFeeReportingRateChanged: (String) -> Unit
) {
    when (target) {
        NumericInputTarget.AMOUNT -> onAmountChanged(
            applyNumericKeypadKey(form.amountText, key, AMOUNT_MAX_DECIMAL_PLACES)
        )
        NumericInputTarget.RECEIVED_AMOUNT -> onReceivedAmountChanged(
            applyNumericKeypadKey(form.receivedAmountText, key, AMOUNT_MAX_DECIMAL_PLACES)
        )
        NumericInputTarget.TRANSFER_RATE -> onTransferRateChanged(
            applyNumericKeypadKey(form.transferRateText, key, RATE_MAX_DECIMAL_PLACES)
        )
        NumericInputTarget.REPORTING_RATE -> onReportingRateChanged(
            applyNumericKeypadKey(form.reportingRateText, key, RATE_MAX_DECIMAL_PLACES)
        )
        NumericInputTarget.TRANSFER_FEE_AMOUNT -> onTransferFeeAmountChanged(
            applyNumericKeypadKey(form.transferFeeAmountText, key, AMOUNT_MAX_DECIMAL_PLACES)
        )
        NumericInputTarget.TRANSFER_FEE_REPORTING_RATE -> onTransferFeeReportingRateChanged(
            applyNumericKeypadKey(form.transferFeeReportingRateText, key, RATE_MAX_DECIMAL_PLACES)
        )
    }
}
