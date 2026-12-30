package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ward.expensetracker.R
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.ui.labelRes
import com.ward.expensetracker.feature.accounts.presentation.ui.ltrIsolate
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.ui.AccountPickerTarget
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionObservationError

@Composable
internal fun AccountSelectionSection(
    isTransfer: Boolean,
    type: TransactionFormType?,
    sourceAccount: AccountUiModel?,
    destinationAccount: AccountUiModel?,
    selectedAccount: AccountUiModel?,
    sourceAccountError: String?,
    destinationAccountError: String?,
    isLoadingAccounts: Boolean,
    accountsObservationError: AddTransactionObservationError?,
    accountCount: Int,
    enabled: Boolean,
    onPickAccount: (AccountPickerTarget) -> Unit,
    onRetryAccounts: () -> Unit,
    onFieldPositioned: (TransactionFormField, LayoutCoordinates) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(4.dp)) {
            if (isTransfer) {
                AccountFieldRow(
                    label = stringResource(R.string.transaction_detail_from_account_label),
                    account = sourceAccount,
                    enabled = enabled,
                    error = sourceAccountError,
                    errorTestTag = "transaction_source_account_error",
                    pickerTestTag = "transaction_source_account_picker",
                    onClick = { onPickAccount(AccountPickerTarget.SOURCE) },
                    modifier = Modifier.onGloballyPositioned {
                        onFieldPositioned(TransactionFormField.SOURCE_ACCOUNT, it)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                AccountFieldRow(
                    label = stringResource(R.string.transaction_detail_to_account_label),
                    account = destinationAccount,
                    enabled = enabled,
                    error = destinationAccountError,
                    errorTestTag = "transaction_destination_account_error",
                    pickerTestTag = "transaction_destination_account_picker",
                    onClick = { onPickAccount(AccountPickerTarget.DESTINATION) },
                    modifier = Modifier.onGloballyPositioned {
                        onFieldPositioned(TransactionFormField.DESTINATION_ACCOUNT, it)
                    }
                )
            } else {
                val target = if (type == TransactionFormType.INCOME) {
                    AccountPickerTarget.DESTINATION
                } else {
                    AccountPickerTarget.SOURCE
                }
                val accountError = if (type == TransactionFormType.INCOME) {
                    destinationAccountError
                } else {
                    sourceAccountError
                }
                val field = if (type == TransactionFormType.INCOME) {
                    TransactionFormField.DESTINATION_ACCOUNT
                } else {
                    TransactionFormField.SOURCE_ACCOUNT
                }
                AccountFieldRow(
                    label = stringResource(
                        if (type == TransactionFormType.INCOME) {
                            R.string.transaction_detail_to_account_label
                        } else {
                            R.string.transaction_detail_from_account_label
                        }
                    ),
                    account = selectedAccount,
                    enabled = enabled,
                    error = accountError,
                    errorTestTag = "transaction_account_error",
                    pickerTestTag = "transaction_account_picker",
                    onClick = { onPickAccount(target) },
                    modifier = Modifier.onGloballyPositioned { onFieldPositioned(field, it) }
                )
            }

            if (isLoadingAccounts || accountsObservationError != null || accountCount == 0) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    AccountObservationStatus(
                        isLoading = isLoadingAccounts,
                        observationError = accountsObservationError,
                        enabled = enabled,
                        onRetry = onRetryAccounts
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountFieldRow(
    label: String,
    account: AccountUiModel?,
    enabled: Boolean,
    error: String?,
    errorTestTag: String?,
    pickerTestTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.6f)
            .testTag(pickerTestTag)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f, fill = false),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = account?.name
                            ?: stringResource(R.string.add_transaction_select_account_placeholder),
                        color = if (account != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (account != null) {
                        val typeLabel = stringResource(account.type.labelRes())
                        val accountMetaCd = stringResource(
                            R.string.add_transaction_account_meta,
                            typeLabel,
                            account.currencyCode
                        )
                        Text(
                            text = stringResource(
                                R.string.add_transaction_account_meta,
                                typeLabel,
                                ltrIsolate(account.currencyCode)
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics {
                                contentDescription = accountMetaCd
                            }
                        )
                    }
                }
                Text(
                    "⌄",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.clearAndSetSemantics {}
                )
            }
        }
        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .let { if (errorTestTag != null) it.testTag(errorTestTag) else it }
            )
        }
    }
}

@Composable
private fun AccountObservationStatus(
    isLoading: Boolean,
    observationError: AddTransactionObservationError?,
    enabled: Boolean,
    onRetry: () -> Unit
) {
    if (isLoading) {
        Text(
            stringResource(R.string.add_transaction_loading_accounts),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
    }
    if (observationError != null) {
        TransactionObservationMessage(
            message = stringResource(R.string.add_transaction_error_load_accounts),
            enabled = enabled,
            onRetry = onRetry
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountSelectionSheet(
    title: String,
    accounts: List<AccountUiModel>,
    disabledAccountId: String?,
    isLoading: Boolean,
    observationError: AddTransactionObservationError?,
    onRetry: () -> Unit,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(
            SheetValue.Hidden,
            SheetValue.Expanded
        ),
    )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleLarge
            )
            if (observationError != null) {
                TransactionObservationMessage(
                    message = stringResource(R.string.add_transaction_error_load_accounts),
                    onRetry = onRetry
                )
            }
            when {
                isLoading && accounts.isEmpty() -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.add_transaction_loading_accounts))
                    }
                }
                accounts.isEmpty() -> Text(stringResource(R.string.add_transaction_no_active_accounts_sheet))
                else -> LazyColumn {
                    items(accounts, key = AccountUiModel::id) { account ->
                        val isDisabled = account.id == disabledAccountId
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 48.dp)
                                .testTag("account_option_${account.id}")
                                .alpha(if (isDisabled) 0.45f else 1f)
                                .clickable(enabled = !isDisabled) { onSelect(account.id) }
                                .padding(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                        ) {
                            Text(
                                account.name,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Medium
                            )
                            val typeLabel = stringResource(account.type.labelRes())
                            val metaTemplate = if (isDisabled) {
                                R.string.add_transaction_account_meta_already_selected
                            } else {
                                R.string.add_transaction_account_meta
                            }
                            val metaCd = stringResource(
                                metaTemplate,
                                typeLabel,
                                account.currencyCode
                            )
                            Text(
                                text = stringResource(
                                    metaTemplate,
                                    typeLabel,
                                    ltrIsolate(account.currencyCode)
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.semantics {
                                    contentDescription = metaCd
                                }
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}
