package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.formatDisplayNumericText
import com.ward.expensetracker.core.presentation.localizedDateFormatter
import com.ward.expensetracker.core.presentation.resolveCategoryName
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.ui.labelRes
import com.ward.expensetracker.feature.accounts.presentation.ui.ltrIsolate
import com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import com.ward.expensetracker.feature.transactions.presentation.ui.components.NumericKeypad
import com.ward.expensetracker.feature.transactions.presentation.ui.components.applyNumericKeypadKey
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionObservationError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionSubmissionError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionUiState
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AmountEntryRequirement
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val AMOUNT_MAX_DECIMAL_PLACES = 2
private const val RATE_MAX_DECIMAL_PLACES = 8

enum class AccountPickerTarget {
    SOURCE,
    DESTINATION
}

private enum class NumericInputTarget {
    AMOUNT,
    RECEIVED_AMOUNT,
    TRANSFER_RATE,
    REPORTING_RATE
}

@Composable
fun AddTransactionContent(
    uiState: AddTransactionUiState,
    accountPickerTarget: AccountPickerTarget?,
    onBack: () -> Unit,
    onTypeSelected: (TransactionFormType?) -> Unit,
    onAccountPickerRequested: (AccountPickerTarget) -> Unit,
    onAccountPickerDismissed: () -> Unit,
    onAccountSelected: (AccountPickerTarget, String) -> Unit,
    onAddAccount: () -> Unit = {},
    onCategorySelected: (String?) -> Unit,
    onAmountChanged: (String) -> Unit,
    onReceivedAmountChanged: (String) -> Unit,
    onReportingRateChanged: (String) -> Unit,
    onTransferRateChanged: (String) -> Unit,
    onNoteChanged: (String) -> Unit,
    onRetryAccounts: () -> Unit,
    onRetryCategories: () -> Unit,
    onClearValidationError: () -> Unit,
    onClearSubmissionError: () -> Unit,
    onSubmit: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    var activeNumericTarget by rememberSaveable { mutableStateOf(NumericInputTarget.AMOUNT) }
    var isNoteFocused by remember { mutableStateOf(false) }

    val isTransfer = uiState.form.type == TransactionFormType.TRANSFER
    val sourceAccount = uiState.accounts.firstOrNull { it.id == uiState.form.sourceAccountId }
    val destinationAccount = uiState.accounts.firstOrNull { it.id == uiState.form.destinationAccountId }
    val selectedAccount = when (uiState.form.type) {
        TransactionFormType.INCOME -> destinationAccount
        TransactionFormType.EXPENSE, TransactionFormType.TRANSFER -> sourceAccount
        null -> null
    }
    val isCrossCurrencyTransfer = isTransfer &&
        sourceAccount != null &&
        destinationAccount != null &&
        sourceAccount.currencyCode != destinationAccount.currencyCode
    val showReportingRate = !isTransfer &&
        selectedAccount != null &&
        selectedAccount.currencyCode != "EGP"

    val visibleNumericTargets = remember(isCrossCurrencyTransfer, showReportingRate) {
        buildSet {
            add(NumericInputTarget.AMOUNT)
            if (isCrossCurrencyTransfer) {
                add(NumericInputTarget.RECEIVED_AMOUNT)
                add(NumericInputTarget.TRANSFER_RATE)
            }
            if (showReportingRate) {
                add(NumericInputTarget.REPORTING_RATE)
            }
        }
    }

    LaunchedEffect(visibleNumericTargets) {
        if (activeNumericTarget !in visibleNumericTargets) {
            activeNumericTarget = NumericInputTarget.AMOUNT
        }
    }

    val effectiveNumericTarget = activeNumericTarget.takeIf { it in visibleNumericTargets }
        ?: NumericInputTarget.AMOUNT

    val isAmountEntryEnabled = uiState.isAmountEntryEnabled
    val amountEntryHelperMessage = when (uiState.amountEntryRequirement) {
        AmountEntryRequirement.READY -> null
        AmountEntryRequirement.NO_ACTIVE_ACCOUNTS ->
            stringResource(R.string.add_transaction_helper_no_active_accounts)
        AmountEntryRequirement.SELECT_ACCOUNT ->
            stringResource(R.string.add_transaction_helper_select_account)
        AmountEntryRequirement.SELECT_SOURCE_ACCOUNT ->
            stringResource(R.string.add_transaction_helper_select_source_account)
        AmountEntryRequirement.SELECT_DESTINATION_ACCOUNT ->
            stringResource(R.string.add_transaction_helper_select_destination_account)
        AmountEntryRequirement.SELECT_BOTH_TRANSFER_ACCOUNTS ->
            stringResource(R.string.add_transaction_helper_select_both_transfer_accounts)
        AmountEntryRequirement.SELECT_DIFFERENT_TRANSFER_ACCOUNTS ->
            stringResource(R.string.add_transaction_helper_select_different_transfer_accounts)
    }

    val selectNumericTarget: (NumericInputTarget) -> Unit = { target ->
        if (isAmountEntryEnabled && target in visibleNumericTargets) {
            focusManager.clearFocus()
            activeNumericTarget = target
        }
    }

    val amountError = uiState.validationError.fieldError(TransactionFormField.AMOUNT)
    val receivedAmountError = uiState.validationError.fieldError(TransactionFormField.RECEIVED_AMOUNT)
    val reportingRateError = uiState.validationError.fieldError(TransactionFormField.REPORTING_RATE)
    val transferRateError = uiState.validationError.fieldError(TransactionFormField.TRANSFER_RATE)
    val sourceAccountError = uiState.validationError.fieldError(TransactionFormField.SOURCE_ACCOUNT)
    val destinationAccountError = uiState.validationError.fieldError(TransactionFormField.DESTINATION_ACCOUNT)
        ?: if (uiState.validationError == TransactionFormValidationError.SameAccountTransfer) {
            TransactionFormValidationError.SameAccountTransfer.messageForUi()
        } else {
            null
        }
    val categoryError = uiState.validationError.fieldError(TransactionFormField.CATEGORY)

    val backCd = stringResource(R.string.add_transaction_action_back_cd)
    val savingCd = stringResource(R.string.add_transaction_saving_cd)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.navigationBars,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.add_transaction_title),
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = backCd }
                    ) {
                        Text(
                            "✕",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val hasVisibleFieldError = amountError != null ||
                    receivedAmountError != null ||
                    reportingRateError != null ||
                    transferRateError != null ||
                    sourceAccountError != null ||
                    destinationAccountError != null ||
                    categoryError != null

                if (!hasVisibleFieldError) {
                    uiState.validationError?.let { error ->
                        ErrorMessage(
                            text = error.messageForUi(),
                            onDismiss = onClearValidationError,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                uiState.submissionError?.let { error ->
                    ErrorMessage(
                        text = error.messageForUi(),
                        onDismiss = onClearSubmissionError,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!isNoteFocused) {
                    NumericKeypad(
                        enabled = isAmountEntryEnabled,
                        onKeyPressed = { key ->
                            if (!isAmountEntryEnabled) return@NumericKeypad
                            val target = activeNumericTarget.takeIf { it in visibleNumericTargets }
                                ?: NumericInputTarget.AMOUNT
                            when (target) {
                                NumericInputTarget.AMOUNT -> onAmountChanged(
                                    applyNumericKeypadKey(
                                        uiState.form.amountText,
                                        key,
                                        AMOUNT_MAX_DECIMAL_PLACES
                                    )
                                )
                                NumericInputTarget.RECEIVED_AMOUNT -> onReceivedAmountChanged(
                                    applyNumericKeypadKey(
                                        uiState.form.receivedAmountText,
                                        key,
                                        AMOUNT_MAX_DECIMAL_PLACES
                                    )
                                )
                                NumericInputTarget.TRANSFER_RATE -> onTransferRateChanged(
                                    applyNumericKeypadKey(
                                        uiState.form.transferRateText,
                                        key,
                                        RATE_MAX_DECIMAL_PLACES
                                    )
                                )
                                NumericInputTarget.REPORTING_RATE -> onReportingRateChanged(
                                    applyNumericKeypadKey(
                                        uiState.form.reportingRateText,
                                        key,
                                        RATE_MAX_DECIMAL_PLACES
                                    )
                                )
                            }
                        }
                    )
                }

                Button(
                    onClick = onSubmit,
                    enabled = !uiState.isSubmitting,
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
                    if (uiState.isSubmitting) {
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
                        Text(
                            text = stringResource(R.string.add_transaction_action_save),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TransactionTypeSelector(
                selectedType = uiState.form.type,
                onTypeSelected = onTypeSelected
            )

            AccountSelectionSection(
                isTransfer = isTransfer,
                type = uiState.form.type,
                sourceAccount = sourceAccount,
                destinationAccount = destinationAccount,
                selectedAccount = selectedAccount,
                sourceAccountError = sourceAccountError,
                destinationAccountError = destinationAccountError,
                isLoadingAccounts = uiState.isLoadingAccounts,
                accountsObservationError = uiState.accountsObservationError,
                accountCount = uiState.accounts.size,
                onPickAccount = { target ->
                    focusManager.clearFocus()
                    onAccountPickerRequested(target)
                },
                onRetryAccounts = onRetryAccounts
            )

            AmountDisplaySection(
                label = stringResource(
                    if (isCrossCurrencyTransfer) {
                        R.string.add_transaction_sent_amount_label
                    } else {
                        R.string.add_transaction_amount_label
                    }
                ),
                amountText = uiState.form.amountText,
                currencyCode = selectedAccount?.currencyCode,
                enabled = isAmountEntryEnabled,
                isActive = isAmountEntryEnabled &&
                    effectiveNumericTarget == NumericInputTarget.AMOUNT &&
                    !isNoteFocused,
                helperMessage = amountEntryHelperMessage,
                showAddAccountAction = uiState.amountEntryRequirement == AmountEntryRequirement.NO_ACTIVE_ACCOUNTS,
                onAddAccount = onAddAccount,
                error = amountError,
                fieldTestTag = "transaction_amount",
                onClick = { selectNumericTarget(NumericInputTarget.AMOUNT) }
            )

            if (!isTransfer) {
                CategorySection(
                    type = uiState.form.type,
                    categories = uiState.availableCategories,
                    selectedId = uiState.form.categoryId,
                    isLoading = uiState.isLoadingCategories,
                    observationError = uiState.categoriesObservationError,
                    error = categoryError,
                    onSelected = onCategorySelected,
                    onRetry = onRetryCategories
                )
            }

            if (isCrossCurrencyTransfer) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NumericInputRowCard(
                        label = stringResource(
                            R.string.add_transaction_received_amount_label,
                            ltrIsolate(destinationAccount.currencyCode)
                        ),
                        value = uiState.form.receivedAmountText,
                        prefix = destinationAccount.currencyCode,
                        placeholder = "0.00",
                        helperText = null,
                        isActive = effectiveNumericTarget == NumericInputTarget.RECEIVED_AMOUNT && !isNoteFocused,
                        error = receivedAmountError,
                        fieldTestTag = "transaction_received_amount",
                        onClick = { selectNumericTarget(NumericInputTarget.RECEIVED_AMOUNT) }
                    )
                    NumericInputRowCard(
                        label = stringResource(R.string.add_transaction_transfer_rate_label),
                        value = uiState.form.transferRateText,
                        prefix = null,
                        placeholder = "0.00",
                        helperText = ltrIsolate(
                            stringResource(
                                R.string.add_transaction_transfer_rate_helper,
                                sourceAccount.currencyCode,
                                destinationAccount.currencyCode
                            )
                        ),
                        isActive = effectiveNumericTarget == NumericInputTarget.TRANSFER_RATE && !isNoteFocused,
                        error = transferRateError,
                        fieldTestTag = "transaction_transfer_rate",
                        onClick = { selectNumericTarget(NumericInputTarget.TRANSFER_RATE) }
                    )
                }
            } else if (showReportingRate) {
                NumericInputRowCard(
                    label = stringResource(R.string.add_transaction_reporting_rate_label),
                    value = uiState.form.reportingRateText,
                    prefix = null,
                    placeholder = "0.00",
                    helperText = ltrIsolate(
                        stringResource(
                            R.string.add_transaction_reporting_rate_helper,
                            selectedAccount.currencyCode
                        )
                    ),
                    isActive = effectiveNumericTarget == NumericInputTarget.REPORTING_RATE && !isNoteFocused,
                    error = reportingRateError,
                    fieldTestTag = "transaction_reporting_rate",
                    onClick = { selectNumericTarget(NumericInputTarget.REPORTING_RATE) }
                )
            }

            DateAndNoteSection(
                noteText = uiState.form.noteText,
                onNoteChanged = onNoteChanged,
                onNoteFocusChanged = { isNoteFocused = it },
                onClearFocus = { focusManager.clearFocus() }
            )
        }
    }

    if (accountPickerTarget != null) {
        val disabledId = if (isTransfer) {
            when (accountPickerTarget) {
                AccountPickerTarget.SOURCE -> uiState.form.destinationAccountId
                AccountPickerTarget.DESTINATION -> uiState.form.sourceAccountId
            }
        } else {
            null
        }
        AccountSelectionSheet(
            title = stringResource(
                when (accountPickerTarget) {
                    AccountPickerTarget.SOURCE -> R.string.add_transaction_select_source_account_title
                    AccountPickerTarget.DESTINATION ->
                        R.string.add_transaction_select_destination_account_title
                }
            ),
            accounts = uiState.accounts,
            disabledAccountId = disabledId,
            isLoading = uiState.isLoadingAccounts,
            observationError = uiState.accountsObservationError,
            onRetry = onRetryAccounts,
            onSelect = { id -> onAccountSelected(accountPickerTarget, id) },
            onDismiss = onAccountPickerDismissed
        )
    }
}

@Composable
private fun TransactionTypeSelector(
    selectedType: TransactionFormType?,
    onTypeSelected: (TransactionFormType?) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        listOf(
            TransactionFormType.EXPENSE,
            TransactionFormType.INCOME,
            TransactionFormType.TRANSFER
        ).forEach { type ->
            val selected = selectedType == type
            val labelRes = when (type) {
                TransactionFormType.EXPENSE -> R.string.transactions_type_expense
                TransactionFormType.INCOME -> R.string.transactions_type_income
                TransactionFormType.TRANSFER -> R.string.transactions_type_transfer
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .testTag("transaction_type_${type.name.lowercase()}")
                    .background(
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .selectable(
                        selected = selected,
                        onClick = { onTypeSelected(type) },
                        role = Role.RadioButton
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(labelRes),
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AmountDisplaySection(
    label: String,
    amountText: String,
    currencyCode: String?,
    enabled: Boolean,
    isActive: Boolean,
    helperMessage: String?,
    showAddAccountAction: Boolean,
    onAddAccount: () -> Unit,
    error: String?,
    fieldTestTag: String,
    onClick: () -> Unit
) {
    val locale = LocalLocale.current.platformLocale
    val displayAmount = remember(amountText, locale) {
        val raw = amountText.ifEmpty { "0.00" }
        formatDisplayNumericText(raw, locale)
    }
    val amountContentDescription = remember(label, amountText, currencyCode) {
        val raw = amountText.ifEmpty { "0.00" }
        val cleanLabel = label.replace("\u2066", "").replace("\u2069", "")
        if (currencyCode != null) "$cleanLabel, $raw $currencyCode" else "$cleanLabel, $raw"
    }

    val borderColor = when {
        error != null -> MaterialTheme.colorScheme.error
        isActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val labelCd = if (currencyCode != null) {
            stringResource(
                R.string.add_transaction_amount_with_currency,
                label,
                currencyCode
            )
        } else {
            label
        }
        Text(
            text = if (currencyCode == null) {
                label
            } else {
                stringResource(
                    R.string.add_transaction_amount_with_currency,
                    label,
                    ltrIsolate(currencyCode)
                )
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.semantics {
                contentDescription = labelCd
            }
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.65f)
                .clip(RoundedCornerShape(20.dp))
                .testTag(fieldTestTag)
                .semantics {
                    contentDescription = amountContentDescription
                }
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(if (isActive || error != null) 1.5.dp else 1.dp, borderColor)
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.Bottom
                ) {
                    if (currencyCode != null) {
                        Text(
                            text = ltrIsolate(currencyCode),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = ltrIsolate(displayAmount),
                        color = if (amountText.isEmpty()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        if (helperMessage != null) {
            Text(
                text = helperMessage,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("amount_entry_helper")
            )
            if (showAddAccountAction) {
                TextButton(
                    onClick = onAddAccount,
                    modifier = Modifier.testTag("add_account_from_transaction")
                ) {
                    Text(
                        text = stringResource(R.string.accounts_action_add),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun CategorySection(
    type: TransactionFormType?,
    categories: List<CategoryUiModel>,
    selectedId: String?,
    isLoading: Boolean,
    observationError: AddTransactionObservationError?,
    error: String?,
    onSelected: (String?) -> Unit,
    onRetry: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(
                if (type == TransactionFormType.EXPENSE) {
                    R.string.add_transaction_category_required_label
                } else {
                    R.string.add_transaction_category_optional_label
                }
            ),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        if (isLoading && categories.isEmpty()) {
            Text(
                stringResource(R.string.add_transaction_loading_categories),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        } else if (categories.isEmpty()) {
            Text(
                text = stringResource(
                    if (type == TransactionFormType.EXPENSE) {
                        R.string.add_transaction_no_expense_categories
                    } else {
                        R.string.add_transaction_no_income_categories
                    }
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { category ->
                    val selected = selectedId == category.id
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(16.dp))
                            .testTag("transaction_category_${category.id}")
                            .clickable { onSelected(if (selected) null else category.id) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        shape = CircleShape
                                    )
                            )
                            Text(
                                text = resolveCategoryName(category.id, category.name),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
        if (observationError != null) {
            ObservationMessage(stringResource(R.string.add_transaction_error_load_categories), onRetry)
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AccountSelectionSection(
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
    onPickAccount: (AccountPickerTarget) -> Unit,
    onRetryAccounts: () -> Unit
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
                    error = sourceAccountError,
                    pickerTestTag = "transaction_source_account_picker",
                    onClick = { onPickAccount(AccountPickerTarget.SOURCE) }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                AccountFieldRow(
                    label = stringResource(R.string.transaction_detail_to_account_label),
                    account = destinationAccount,
                    error = destinationAccountError,
                    pickerTestTag = "transaction_destination_account_picker",
                    onClick = { onPickAccount(AccountPickerTarget.DESTINATION) }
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
                AccountFieldRow(
                    label = stringResource(
                        if (type == TransactionFormType.INCOME) {
                            R.string.transaction_detail_to_account_label
                        } else {
                            R.string.transaction_detail_from_account_label
                        }
                    ),
                    account = selectedAccount,
                    error = accountError,
                    pickerTestTag = "transaction_account_picker",
                    onClick = { onPickAccount(target) }
                )
            }

            if (isLoadingAccounts || accountsObservationError != null || accountCount == 0) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    AccountObservationStatus(
                        isLoading = isLoadingAccounts,
                        observationError = accountsObservationError,
                        onRetry = onRetryAccounts
                    )
                }
            }
        }
    }
}

@Composable
private fun DateAndNoteSection(
    noteText: String,
    onNoteChanged: (String) -> Unit,
    onNoteFocusChanged: (Boolean) -> Unit,
    onClearFocus: () -> Unit
) {
    val locale = LocalLocale.current.platformLocale
    val zoneId = ZoneId.systemDefault()
    val dateFormatter = remember(locale, zoneId) {
        localizedDateFormatter(locale, zoneId, FormatStyle.LONG)
    }
    val today = remember(dateFormatter) {
        dateFormatter.format(LocalDate.now(zoneId))
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(4.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.add_transaction_date_label),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    today,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            OutlinedTextField(
                value = noteText,
                onValueChange = onNoteChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transaction_note")
                    .onFocusChanged { onNoteFocusChanged(it.isFocused) },
                label = {
                    Text(
                        stringResource(R.string.add_transaction_note_label),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    cursorColor = MaterialTheme.colorScheme.primary
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onClearFocus() })
            )
        }
    }
}

@Composable
private fun AccountFieldRow(
    label: String,
    account: AccountUiModel?,
    error: String?,
    pickerTestTag: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(pickerTestTag)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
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
                Text("⌄", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
        }
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun NumericInputRowCard(
    label: String,
    value: String,
    prefix: String?,
    placeholder: String,
    helperText: String?,
    isActive: Boolean,
    error: String?,
    fieldTestTag: String,
    onClick: () -> Unit
) {
    val locale = LocalLocale.current.platformLocale
    val displayValue = remember(value, placeholder, locale) {
        val raw = if (value.isEmpty()) placeholder else value
        formatDisplayNumericText(raw, locale)
    }
    val cardContentDescription = remember(label, value, placeholder, prefix) {
        val raw = if (value.isEmpty()) placeholder else value
        val cleanLabel = label.replace("\u2066", "").replace("\u2069", "")
        if (prefix != null) "$cleanLabel, $raw $prefix" else "$cleanLabel, $raw"
    }

    val borderColor = when {
        error != null -> MaterialTheme.colorScheme.error
        isActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .testTag(fieldTestTag)
                .semantics {
                    contentDescription = cardContentDescription
                }
                .clickable(role = Role.Button, onClick = onClick),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(if (isActive || error != null) 1.5.dp else 1.dp, borderColor)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    if (helperText != null) {
                        Text(
                            helperText,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                }
                Text(
                    text = when {
                        prefix != null -> ltrIsolate("$prefix $displayValue")
                        else -> ltrIsolate(displayValue)
                    },
                    color = if (value.isEmpty()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun AccountObservationStatus(
    isLoading: Boolean,
    observationError: AddTransactionObservationError?,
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
        ObservationMessage(stringResource(R.string.add_transaction_error_load_accounts), onRetry)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountSelectionSheet(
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
                ObservationMessage(stringResource(R.string.add_transaction_error_load_accounts), onRetry)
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
                                .testTag("account_option_${account.id}")
                                .alpha(if (isDisabled) 0.45f else 1f)
                                .clickable(enabled = !isDisabled) { onSelect(account.id) }
                                .padding(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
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

@Composable
private fun ObservationMessage(message: String, onRetry: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            message,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall
        )
        TextButton(onClick = onRetry) { Text(stringResource(R.string.transactions_action_retry)) }
    }
}

@Composable
private fun ErrorMessage(
    text: String,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
            if (onDismiss != null) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.transactions_action_dismiss)) }
            }
        }
    }
}

@Composable
private fun TransactionFormValidationError?.fieldError(field: TransactionFormField): String? = when (this) {
    is TransactionFormValidationError.MissingRequiredField -> if (this.field == field) messageForUi() else null
    is TransactionFormValidationError.InvalidDecimal -> if (this.field == field) messageForUi() else null
    is TransactionFormValidationError.NonPositiveAmount -> if (this.field == field) messageForUi() else null
    is TransactionFormValidationError.AmountRoundsToZero -> if (this.field == field) messageForUi() else null
    is TransactionFormValidationError.AmountOverflow -> if (this.field == field) messageForUi() else null
    is TransactionFormValidationError.InvalidRate -> if (this.field == field) messageForUi() else null
    is TransactionFormValidationError.IrrelevantField -> if (this.field == field) messageForUi() else null
    TransactionFormValidationError.SameAccountTransfer, null -> null
}

@Composable
private fun TransactionFormValidationError.messageForUi(): String = stringResource(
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
    }
)

@Composable
private fun AddTransactionSubmissionError.messageForUi(): String = stringResource(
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
        AddTransactionSubmissionError.Unexpected ->
            R.string.add_transaction_error_submit_unexpected
    }
)
