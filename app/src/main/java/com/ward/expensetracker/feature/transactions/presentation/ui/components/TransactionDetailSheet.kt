package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.core.presentation.formatExchangeRate
import com.ward.expensetracker.core.presentation.localizedDateTimeFormatter
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.feature.transactions.presentation.model.LinkedTransferFeeStatus
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryItemUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransferAccountPerspective
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionsMutationError
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDetailSheet(
    item: TransactionHistoryItemUiModel,
    isConfirmingVoid: Boolean,
    isVoiding: Boolean,
    mutationError: TransactionsMutationError?,
    onRequestVoidConfirm: () -> Unit,
    onConfirmVoid: () -> Unit,
    onDismissVoidConfirm: () -> Unit,
    onDismissSheet: () -> Unit
) {
    val locale = LocalLocale.current.platformLocale
    val zoneId = ZoneId.systemDefault()
    val dateTimeFormatter = remember(locale, zoneId) {
        localizedDateTimeFormatter(
            locale = locale,
            zoneId = zoneId,
            dateStyle = FormatStyle.LONG,
            timeStyle = FormatStyle.SHORT
        )
    }

    val primaryAmountText = remember(item, locale) {
        when (item) {
            is TransactionHistoryItemUiModel.Income -> MoneyFormatter.format(
                minorUnits = item.amount.minorUnits,
                currency = item.amount.currency,
                locale = locale,
                prefix = "+"
            )
            is TransactionHistoryItemUiModel.Expense -> MoneyFormatter.format(
                minorUnits = item.amount.minorUnits,
                currency = item.amount.currency,
                locale = locale,
                prefix = "-"
            )
            is TransactionHistoryItemUiModel.Transfer -> {
                when (item.accountPerspective) {
                    TransferAccountPerspective.OUTGOING -> MoneyFormatter.format(
                        minorUnits = item.sentAmount.minorUnits,
                        currency = item.sentAmount.currency,
                        locale = locale,
                        prefix = "-"
                    )
                    TransferAccountPerspective.INCOMING -> MoneyFormatter.format(
                        minorUnits = item.receivedAmount.minorUnits,
                        currency = item.receivedAmount.currency,
                        locale = locale,
                        prefix = "+"
                    )
                    TransferAccountPerspective.GLOBAL -> MoneyFormatter.format(
                        minorUnits = item.sentAmount.minorUnits,
                        currency = item.sentAmount.currency,
                        locale = locale
                    )
                }
            }
        }
    } ?: item.primaryAmountDisplay

    val secondaryAmountText = remember(item, locale) {
        if (item is TransactionHistoryItemUiModel.Transfer && item.isCrossCurrency) {
            val targetMoney = when (item.accountPerspective) {
                TransferAccountPerspective.OUTGOING -> item.receivedAmount
                TransferAccountPerspective.INCOMING -> item.sentAmount
                TransferAccountPerspective.GLOBAL -> item.receivedAmount
            }
            MoneyFormatter.format(
                minorUnits = targetMoney.minorUnits,
                currency = targetMoney.currency,
                locale = locale
            )
        } else {
            null
        }
    } ?: item.secondaryAmountDisplay

    val sentAmountText = remember(item, locale) {
        if (item is TransactionHistoryItemUiModel.Transfer) {
            MoneyFormatter.format(
                minorUnits = item.sentAmount.minorUnits,
                currency = item.sentAmount.currency,
                locale = locale
            )
        } else {
            null
        }
    } ?: (item as? TransactionHistoryItemUiModel.Transfer)?.sentAmountDisplay

    val receivedAmountText = remember(item, locale) {
        if (item is TransactionHistoryItemUiModel.Transfer) {
            MoneyFormatter.format(
                minorUnits = item.receivedAmount.minorUnits,
                currency = item.receivedAmount.currency,
                locale = locale
            )
        } else {
            null
        }
    } ?: (item as? TransactionHistoryItemUiModel.Transfer)?.receivedAmountDisplay
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { targetValue ->
            targetValue != SheetValue.Hidden || (!isConfirmingVoid && !isVoiding)
        }
    )

    ModalBottomSheet(
        onDismissRequest = {
            if (!isConfirmingVoid && !isVoiding) {
                onDismissSheet()
            }
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("transaction_detail_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.transaction_detail_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                DetailStatusBadge(item = item)
            }

            val categoryRef = when (item) {
                is TransactionHistoryItemUiModel.Income -> item.category
                is TransactionHistoryItemUiModel.Expense -> item.category
                is TransactionHistoryItemUiModel.Transfer -> null
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = resolveTitleText(item.title, categoryRef),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = ltrIsolate(primaryAmountText),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.isExcludedFromCalculations) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textDecoration = if (item.isExcludedFromCalculations) {
                            TextDecoration.LineThrough
                        } else {
                            TextDecoration.None
                        },
                        modifier = Modifier.semantics {
                            contentDescription = primaryAmountText
                        }
                    )
                    secondaryAmountText?.let { secondary ->
                        Text(
                            text = stringResource(
                                R.string.transactions_transfer_secondary_amount,
                                ltrIsolate(secondary)
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = if (item.isExcludedFromCalculations) {
                                TextDecoration.LineThrough
                            } else {
                                TextDecoration.None
                            }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DetailFieldRow(
                    label = stringResource(R.string.transaction_detail_status_label),
                    value = statusLabel(item)
                )
                DetailFieldRow(
                    label = stringResource(R.string.transaction_detail_type_label),
                    value = typeLabel(item)
                )

                when (item) {
                    is TransactionHistoryItemUiModel.Income -> {
                        DetailFieldRow(
                            label = stringResource(R.string.transaction_detail_amount_label),
                            value = ltrIsolate(primaryAmountText)
                        )
                        DetailFieldRow(
                            label = stringResource(R.string.transaction_detail_account_label),
                            value = formatAccountLabel(item.destinationAccount)
                        )
                        item.category?.let { category ->
                            DetailFieldRow(
                                label = stringResource(R.string.transaction_detail_category_label),
                                value = formatCategoryLabel(category)
                            )
                        }
                        if (item.amount.currency.code != "EGP") {
                            val formattedReportingRate = formatExchangeRate(item.reportingRate.egpPerUnit, locale)
                            DetailFieldRow(
                                label = stringResource(R.string.transaction_detail_reporting_rate_label),
                                value = ltrIsolate(
                                    stringResource(
                                        R.string.transaction_detail_reporting_rate_value,
                                        item.reportingRate.currency.code,
                                        formattedReportingRate
                                    )
                                )
                            )
                        }
                    }

                    is TransactionHistoryItemUiModel.Expense -> {
                        DetailFieldRow(
                            label = stringResource(R.string.transaction_detail_amount_label),
                            value = ltrIsolate(primaryAmountText)
                        )
                        DetailFieldRow(
                            label = stringResource(R.string.transaction_detail_account_label),
                            value = formatAccountLabel(item.sourceAccount)
                        )
                        item.category?.let { category ->
                            DetailFieldRow(
                                label = stringResource(R.string.transaction_detail_category_label),
                                value = formatCategoryLabel(category)
                            )
                        }
                        item.transferFeeForId?.let { parentId ->
                            DetailFieldRow(
                                label = stringResource(R.string.transaction_detail_parent_transfer_label),
                                value = parentId
                            )
                        }
                        if (item.amount.currency.code != "EGP") {
                            val formattedReportingRate = formatExchangeRate(item.reportingRate.egpPerUnit, locale)
                            DetailFieldRow(
                                label = stringResource(R.string.transaction_detail_reporting_rate_label),
                                value = ltrIsolate(
                                    stringResource(
                                        R.string.transaction_detail_reporting_rate_value,
                                        item.reportingRate.currency.code,
                                        formattedReportingRate
                                    )
                                )
                            )
                        }
                    }

                    is TransactionHistoryItemUiModel.Transfer -> {
                        DetailFieldRow(
                            label = stringResource(R.string.transaction_detail_sent_label),
                            value = ltrIsolate(sentAmountText ?: item.sentAmountDisplay)
                        )
                        DetailFieldRow(
                            label = stringResource(R.string.transaction_detail_received_label),
                            value = ltrIsolate(receivedAmountText ?: item.receivedAmountDisplay)
                        )
                        DetailFieldRow(
                            label = stringResource(R.string.transaction_detail_from_account_label),
                            value = formatAccountLabel(item.sourceAccount)
                        )
                        DetailFieldRow(
                            label = stringResource(R.string.transaction_detail_to_account_label),
                            value = formatAccountLabel(item.destinationAccount)
                        )
                        item.appliedRate?.let { rate ->
                            val formattedTransferRate = formatExchangeRate(rate.toPerFrom, locale)
                            DetailFieldRow(
                                label = stringResource(R.string.transaction_detail_transfer_rate_label),
                                value = ltrIsolate(
                                    stringResource(
                                        R.string.transaction_detail_transfer_rate_value,
                                        rate.fromCurrency.code,
                                        formattedTransferRate,
                                        rate.toCurrency.code
                                    )
                                )
                            )
                        }
                        item.linkedFee?.let { linkedFee ->
                            val feeAmountFormatted = MoneyFormatter.format(
                                minorUnits = linkedFee.amount.minorUnits,
                                currency = linkedFee.amount.currency,
                                locale = locale,
                                prefix = "-"
                            )
                            val isolatedFeeAmount = ltrIsolate(feeAmountFormatted)
                            val feeText = when (linkedFee.status) {
                                LinkedTransferFeeStatus.ACTIVE -> stringResource(
                                    R.string.transaction_detail_linked_fee_active,
                                    isolatedFeeAmount
                                )
                                LinkedTransferFeeStatus.DIRECTLY_VOIDED -> stringResource(
                                    R.string.transaction_detail_linked_fee_voided,
                                    isolatedFeeAmount
                                )
                                LinkedTransferFeeStatus.EXCLUDED_BY_VOIDED_PARENT -> stringResource(
                                    R.string.transaction_detail_linked_fee_excluded,
                                    isolatedFeeAmount
                                )
                            }
                            DetailFieldRow(
                                label = stringResource(R.string.transaction_detail_linked_fee_label),
                                value = feeText
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                DetailFieldRow(
                    label = stringResource(R.string.transaction_detail_occurred_at_label),
                    value = dateTimeFormatter.format(item.occurredAt)
                )
                DetailFieldRow(
                    label = stringResource(R.string.transaction_detail_created_at_label),
                    value = dateTimeFormatter.format(item.createdAt)
                )
                item.voidedAt?.let { voidedAt ->
                    DetailFieldRow(
                        label = stringResource(R.string.transaction_detail_voided_at_label),
                        value = dateTimeFormatter.format(voidedAt)
                    )
                }
                item.note?.let { note ->
                    DetailFieldRow(
                        label = stringResource(R.string.transaction_detail_note_label),
                        value = note
                    )
                }
            }

            if (!item.isVoided && item.isExcludedByVoidedParentTransfer) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transaction_detail_excluded_fee_notice"),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = stringResource(R.string.transaction_detail_excluded_fee_explanation),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!item.isVoided && !item.isExcludedByVoidedParentTransfer) {
                    OutlinedButton(
                        onClick = onRequestVoidConfirm,
                        enabled = !isVoiding,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("transaction_detail_void_button")
                    ) {
                        Text(text = stringResource(R.string.transaction_detail_action_void))
                    }
                }
                TextButton(
                    onClick = onDismissSheet,
                    enabled = !isVoiding,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("transaction_detail_close_button")
                ) {
                    Text(text = stringResource(R.string.transaction_detail_action_close))
                }
            }
        }
    }

    if (isConfirmingVoid && !item.isVoided && !item.isExcludedByVoidedParentTransfer) {
        TransactionVoidConfirmDialog(
            item = item,
            isVoiding = isVoiding,
            mutationError = mutationError,
            onConfirm = onConfirmVoid,
            onDismiss = onDismissVoidConfirm
        )
    }
}

@Composable
private fun TransactionVoidConfirmDialog(
    item: TransactionHistoryItemUiModel,
    isVoiding: Boolean,
    mutationError: TransactionsMutationError?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val progressDescription = stringResource(R.string.transaction_void_progress_cd)
    AlertDialog(
        onDismissRequest = { if (!isVoiding) onDismiss() },
        title = {
            Text(text = stringResource(R.string.transaction_void_confirm_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.transaction_void_confirm_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (item is TransactionHistoryItemUiModel.Transfer) {
                    val locale = LocalLocale.current.platformLocale
                    item.linkedFee?.let { linkedFee ->
                        val feeAmountFormatted = remember(linkedFee.amount, locale) {
                            MoneyFormatter.format(
                                minorUnits = linkedFee.amount.minorUnits,
                                currency = linkedFee.amount.currency,
                                locale = locale,
                                prefix = "-"
                            )
                        }
                        val isolatedFeeAmount = ltrIsolate(feeAmountFormatted)
                        val feeNotice = when (linkedFee.status) {
                            LinkedTransferFeeStatus.ACTIVE -> stringResource(
                                R.string.transaction_void_confirm_linked_fee_active,
                                isolatedFeeAmount
                            )
                            LinkedTransferFeeStatus.DIRECTLY_VOIDED -> stringResource(
                                R.string.transaction_void_confirm_linked_fee_voided,
                                isolatedFeeAmount
                            )
                            LinkedTransferFeeStatus.EXCLUDED_BY_VOIDED_PARENT -> stringResource(
                                R.string.transaction_void_confirm_linked_fee_excluded,
                                isolatedFeeAmount
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("transaction_void_linked_fee_notice"),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = feeNotice,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                if (isVoiding) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = progressDescription }
                    )
                }

                mutationError?.let { error ->
                    Text(
                        text = mutationErrorMessage(error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag("transaction_void_error_text")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !isVoiding,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("transaction_void_confirm_button")
            ) {
                Text(
                    text = if (isVoiding) {
                        stringResource(R.string.transaction_void_action_voiding)
                    } else {
                        stringResource(R.string.transaction_void_action_confirm)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isVoiding,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("transaction_void_cancel_button")
            ) {
                Text(text = stringResource(R.string.transaction_void_action_cancel))
            }
        }
    )
}

@Composable
private fun DetailStatusBadge(item: TransactionHistoryItemUiModel) {
    when {
        item.isVoided -> StatusBadge(
            text = stringResource(R.string.transactions_badge_voided),
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.testTag("transaction_detail_status_badge")
        )
        item.isExcludedByVoidedParentTransfer -> StatusBadge(
            text = stringResource(R.string.transactions_badge_excluded_parent),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("transaction_detail_status_badge")
        )
        else -> StatusBadge(
            text = stringResource(R.string.transaction_detail_status_active),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.testTag("transaction_detail_status_badge")
        )
    }
}

@Composable
private fun DetailFieldRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 16.dp)
        )
        Spacer(modifier = Modifier.height(0.dp))
        val cleanValue = remember(value) {
            value.replace("\u2066", "").replace("\u2069", "")
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = if (cleanValue != value) {
                Modifier.semantics { contentDescription = cleanValue }
            } else {
                Modifier
            }
        )
    }
}

@Composable
private fun statusLabel(item: TransactionHistoryItemUiModel): String = when {
    item.isVoided -> stringResource(R.string.transaction_detail_status_voided)
    item.isExcludedByVoidedParentTransfer -> stringResource(R.string.transaction_detail_status_excluded_parent)
    else -> stringResource(R.string.transaction_detail_status_active)
}

@Composable
private fun typeLabel(item: TransactionHistoryItemUiModel): String = when (item) {
    is TransactionHistoryItemUiModel.Income -> stringResource(R.string.transactions_type_income)
    is TransactionHistoryItemUiModel.Expense -> if (item.isTransferFee) {
        stringResource(R.string.transactions_type_transfer_fee)
    } else {
        stringResource(R.string.transactions_type_expense)
    }
    is TransactionHistoryItemUiModel.Transfer -> stringResource(R.string.transactions_type_transfer)
}

@Composable
private fun mutationErrorMessage(error: TransactionsMutationError): String = when (error) {
    TransactionsMutationError.TransactionNotFound -> stringResource(R.string.transaction_void_error_not_found)
    TransactionsMutationError.TransactionAlreadyVoided -> stringResource(R.string.transaction_void_error_already_voided)
    TransactionsMutationError.InvalidVoidTimestamp -> stringResource(R.string.transaction_void_error_invalid_timestamp)
    TransactionsMutationError.Unexpected -> stringResource(R.string.transaction_void_error_unexpected)
}
