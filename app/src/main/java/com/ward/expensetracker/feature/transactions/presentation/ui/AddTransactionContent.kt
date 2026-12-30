package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ward.expensetracker.R
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormMapper
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import com.ward.expensetracker.feature.transactions.presentation.ui.components.AccountSelectionSection
import com.ward.expensetracker.feature.transactions.presentation.ui.components.AccountSelectionSheet
import com.ward.expensetracker.feature.transactions.presentation.ui.components.AmountDisplaySection
import com.ward.expensetracker.feature.transactions.presentation.ui.components.CategorySection
import com.ward.expensetracker.feature.transactions.presentation.ui.components.NumericInputTarget
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransactionDateAndNoteSection
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransactionFormBottomBar
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransactionRateSection
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransactionTypeSelector
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransferFeeSection
import com.ward.expensetracker.feature.transactions.presentation.ui.components.fieldError
import com.ward.expensetracker.feature.transactions.presentation.ui.components.hasInlineFieldError
import com.ward.expensetracker.feature.transactions.presentation.ui.components.targetField
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionUiState
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AmountEntryRequirement
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

enum class AccountPickerTarget {
    SOURCE,
    DESTINATION
}

@OptIn(ExperimentalMaterial3Api::class)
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
    onOccurredDateSelected: (LocalDate) -> Unit = {},
    onOccurredTimeSelected: (LocalTime) -> Unit = {},
    onTransferFeeAmountChanged: (String) -> Unit = {},
    onTransferFeeCategorySelected: (String?) -> Unit = {},
    onTransferFeeReportingRateChanged: (String) -> Unit = {},
    onCopyTransferRateToFeeReportingRate: () -> Unit = {},
    onNoteChanged: (String) -> Unit,
    onRetryAccounts: () -> Unit,
    onRetryCategories: () -> Unit,
    onClearValidationError: () -> Unit,
    onClearSubmissionError: () -> Unit,
    onRefreshDefaultDateTime: () -> Unit = {},
    onSubmit: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scrollState = rememberScrollState()
    val scrollMarginPx = with(LocalDensity.current) { 16.dp.toPx() }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var contentCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val fieldCoordinates = remember { mutableStateMapOf<TransactionFormField, LayoutCoordinates>() }
    var activeNumericTarget by rememberSaveable { mutableStateOf(NumericInputTarget.AMOUNT) }
    var isNoteFocused by remember { mutableStateOf(false) }
    var submitAttemptId by remember { mutableIntStateOf(0) }
    var lastScrolledErrorKey by remember {
        mutableStateOf<Pair<TransactionFormValidationError, Int>?>(null)
    }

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
    val hasPositiveTransferFee = isTransfer &&
        TransactionFormMapper.isPositiveDecimalText(uiState.form.transferFeeAmountText)
    val showTransferFeeReportingRate = hasPositiveTransferFee &&
        sourceAccount != null &&
        sourceAccount.currencyCode != "EGP"

    val visibleNumericTargets = remember(
        isTransfer,
        isCrossCurrencyTransfer,
        showReportingRate,
        showTransferFeeReportingRate
    ) {
        buildSet {
            add(NumericInputTarget.AMOUNT)
            if (isCrossCurrencyTransfer) {
                add(NumericInputTarget.RECEIVED_AMOUNT)
                add(NumericInputTarget.TRANSFER_RATE)
            }
            if (showReportingRate) {
                add(NumericInputTarget.REPORTING_RATE)
            }
            if (isTransfer) {
                add(NumericInputTarget.TRANSFER_FEE_AMOUNT)
            }
            if (showTransferFeeReportingRate) {
                add(NumericInputTarget.TRANSFER_FEE_REPORTING_RATE)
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

    val isFormEditable = !uiState.isSubmitting
    val isAmountEntryEnabled = uiState.isAmountEntryEnabled
    val isAmountControlEnabled = isAmountEntryEnabled && isFormEditable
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
        if (isAmountControlEnabled && target in visibleNumericTargets) {
            focusManager.clearFocus()
            activeNumericTarget = target
        }
    }

    val validationError = uiState.validationError
    val hasInlineFieldError = validationError.hasInlineFieldError(
        type = uiState.form.type,
        isCrossCurrencyTransfer = isCrossCurrencyTransfer,
        showReportingRate = showReportingRate,
        sourceAccountCurrencyCode = sourceAccount?.currencyCode
    )

    LaunchedEffect(validationError, submitAttemptId, isNoteFocused) {
        if (validationError == null) {
            lastScrolledErrorKey = null
            return@LaunchedEffect
        }
        if (isNoteFocused) return@LaunchedEffect

        val eventKey = validationError to submitAttemptId
        if (eventKey == lastScrolledErrorKey) return@LaunchedEffect

        val targetField = validationError.targetField()
        // Wait for IME dismissal, keypad re-appearance, and inline error layout passes to settle.
        withFrameNanos { }
        withFrameNanos { }

        val contentCoords = contentCoordinates
        val targetCoords = fieldCoordinates[targetField]
        if (contentCoords != null &&
            contentCoords.isAttached &&
            targetCoords != null &&
            targetCoords.isAttached &&
            viewportHeightPx > 0
        ) {
            val fieldTop = contentCoords.localPositionOf(targetCoords, Offset.Zero).y
            val fieldHeight = targetCoords.size.height.toFloat()
            val fieldBottom = fieldTop + fieldHeight
            val currentScroll = scrollState.value.toFloat()
            val viewportTop = currentScroll
            val viewportBottom = currentScroll + viewportHeightPx.toFloat()
            val visibilityTolerancePx = 2f

            val alreadyVisible = if (fieldHeight <= viewportHeightPx.toFloat()) {
                fieldTop >= viewportTop - visibilityTolerancePx &&
                    fieldBottom <= viewportBottom + visibilityTolerancePx
            } else {
                fieldTop in (viewportTop - visibilityTolerancePx)..(viewportTop + scrollMarginPx)
            }

            if (!alreadyVisible) {
                val maxScroll = scrollState.maxValue.toFloat()
                val desiredScroll = when {
                    fieldTop < viewportTop ->
                        (fieldTop - scrollMarginPx).coerceIn(0f, maxScroll)
                    fieldBottom > viewportBottom -> {
                        val alignBottom = fieldBottom - viewportHeightPx + scrollMarginPx
                        val keepTopVisible = (fieldTop - scrollMarginPx).coerceAtLeast(0f)
                        minOf(alignBottom, keepTopVisible).coerceIn(0f, maxScroll)
                    }
                    else -> currentScroll
                }
                val targetScrollInt = desiredScroll.roundToInt()
                if (targetScrollInt != scrollState.value) {
                    scrollState.animateScrollTo(targetScrollInt)
                }
            }
        }
        lastScrolledErrorKey = eventKey
    }

    val backCd = stringResource(R.string.add_transaction_action_back_cd)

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
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = backCd }
                    ) {
                        Text(
                            "✕",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clearAndSetSemantics {}
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            TransactionFormBottomBar(
                form = uiState.form,
                destinationCurrencyCode = destinationAccount?.currencyCode,
                isCrossCurrencyTransfer = isCrossCurrencyTransfer,
                effectiveNumericTarget = effectiveNumericTarget,
                isNoteFocused = isNoteFocused,
                isFormEditable = isFormEditable,
                isAmountControlEnabled = isAmountControlEnabled,
                isSubmitting = uiState.isSubmitting,
                hasInlineFieldError = hasInlineFieldError,
                validationError = validationError,
                submissionError = uiState.submissionError,
                onClearValidationError = onClearValidationError,
                onClearSubmissionError = onClearSubmissionError,
                onAmountChanged = onAmountChanged,
                onReceivedAmountChanged = onReceivedAmountChanged,
                onTransferRateChanged = onTransferRateChanged,
                onReportingRateChanged = onReportingRateChanged,
                onTransferFeeAmountChanged = onTransferFeeAmountChanged,
                onTransferFeeReportingRateChanged = onTransferFeeReportingRateChanged,
                onSaveClick = {
                    if (uiState.isSubmitting) return@TransactionFormBottomBar
                    keyboardController?.hide()
                    focusManager.clearFocus(force = true)
                    submitAttemptId += 1
                    onSubmit()
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .onSizeChanged { viewportHeightPx = it.height }
                .verticalScroll(scrollState)
                .onGloballyPositioned { contentCoordinates = it }
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TransactionTypeSelector(
                selectedType = uiState.form.type,
                enabled = isFormEditable,
                onTypeSelected = onTypeSelected,
                modifier = Modifier.onGloballyPositioned {
                    fieldCoordinates[TransactionFormField.TYPE] = it
                }
            )

            AccountSelectionSection(
                isTransfer = isTransfer,
                type = uiState.form.type,
                sourceAccount = sourceAccount,
                destinationAccount = destinationAccount,
                selectedAccount = selectedAccount,
                sourceAccountError = validationError.fieldError(TransactionFormField.SOURCE_ACCOUNT),
                destinationAccountError =
                    validationError.fieldError(TransactionFormField.DESTINATION_ACCOUNT),
                isLoadingAccounts = uiState.isLoadingAccounts,
                accountsObservationError = uiState.accountsObservationError,
                accountCount = uiState.accounts.size,
                enabled = isFormEditable,
                onPickAccount = { target ->
                    if (isFormEditable) {
                        focusManager.clearFocus()
                        onAccountPickerRequested(target)
                    }
                },
                onRetryAccounts = onRetryAccounts,
                onFieldPositioned = { field, coords -> fieldCoordinates[field] = coords }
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
                enabled = isAmountControlEnabled,
                isAddAccountEnabled = isFormEditable,
                isActive = isAmountControlEnabled &&
                    effectiveNumericTarget == NumericInputTarget.AMOUNT &&
                    !isNoteFocused,
                helperMessage = amountEntryHelperMessage,
                showAddAccountAction = uiState.amountEntryRequirement == AmountEntryRequirement.NO_ACTIVE_ACCOUNTS,
                onAddAccount = onAddAccount,
                error = validationError.fieldError(TransactionFormField.AMOUNT),
                errorTestTag = "transaction_amount_error",
                fieldTestTag = "transaction_amount",
                onClick = { selectNumericTarget(NumericInputTarget.AMOUNT) },
                modifier = Modifier.onGloballyPositioned {
                    fieldCoordinates[TransactionFormField.AMOUNT] = it
                }
            )

            if (!isTransfer) {
                CategorySection(
                    type = uiState.form.type,
                    categories = uiState.availableCategories,
                    selectedId = uiState.form.categoryId,
                    isLoading = uiState.isLoadingCategories,
                    observationError = uiState.categoriesObservationError,
                    enabled = isFormEditable,
                    error = validationError.fieldError(TransactionFormField.CATEGORY),
                    errorTestTag = "transaction_category_error",
                    onSelected = onCategorySelected,
                    onRetry = onRetryCategories,
                    modifier = Modifier.onGloballyPositioned {
                        fieldCoordinates[TransactionFormField.CATEGORY] = it
                    }
                )
            }

            TransactionRateSection(
                isCrossCurrencyTransfer = isCrossCurrencyTransfer,
                showReportingRate = showReportingRate,
                sourceAccount = sourceAccount,
                destinationAccount = destinationAccount,
                selectedAccount = selectedAccount,
                receivedAmountText = uiState.form.receivedAmountText,
                transferRateText = uiState.form.transferRateText,
                reportingRateText = uiState.form.reportingRateText,
                isAmountControlEnabled = isAmountControlEnabled,
                effectiveNumericTarget = effectiveNumericTarget,
                isNoteFocused = isNoteFocused,
                receivedAmountError =
                    validationError.fieldError(TransactionFormField.RECEIVED_AMOUNT),
                transferRateError = validationError.fieldError(TransactionFormField.TRANSFER_RATE),
                reportingRateError = validationError.fieldError(TransactionFormField.REPORTING_RATE),
                onSelectNumericTarget = selectNumericTarget,
                onFieldPositioned = { field, coords -> fieldCoordinates[field] = coords }
            )

            if (isTransfer) {
                TransferFeeSection(
                    sourceAccount = sourceAccount,
                    destinationAccount = destinationAccount,
                    feeAmountText = uiState.form.transferFeeAmountText,
                    selectedFeeCategoryId = uiState.form.transferFeeCategoryId,
                    expenseCategories = uiState.availableExpenseCategories,
                    isLoadingCategories = uiState.isLoadingCategories,
                    feeReportingRateText = uiState.form.transferFeeReportingRateText,
                    transferRateText = uiState.form.transferRateText,
                    isAmountEntryEnabled = isAmountEntryEnabled,
                    isSubmitting = uiState.isSubmitting,
                    isFeeAmountActive = effectiveNumericTarget == NumericInputTarget.TRANSFER_FEE_AMOUNT &&
                        !isNoteFocused,
                    isFeeReportingRateActive =
                        effectiveNumericTarget == NumericInputTarget.TRANSFER_FEE_REPORTING_RATE &&
                            !isNoteFocused,
                    feeAmountError = validationError.fieldError(TransactionFormField.TRANSFER_FEE),
                    feeCategoryError =
                        validationError.fieldError(TransactionFormField.TRANSFER_FEE_CATEGORY),
                    feeReportingRateError =
                        validationError.fieldError(TransactionFormField.TRANSFER_FEE_REPORTING_RATE),
                    onFeeAmountClick = { selectNumericTarget(NumericInputTarget.TRANSFER_FEE_AMOUNT) },
                    onFeeCategorySelected = onTransferFeeCategorySelected,
                    onFeeReportingRateClick = {
                        selectNumericTarget(NumericInputTarget.TRANSFER_FEE_REPORTING_RATE)
                    },
                    onCopyTransferRate = onCopyTransferRateToFeeReportingRate,
                    onFieldPositioned = { field, coords -> fieldCoordinates[field] = coords }
                )
            }

            TransactionDateAndNoteSection(
                occurredDate = uiState.form.occurredDate,
                occurredTime = uiState.form.occurredTime,
                defaultDate = uiState.defaultOccurredDate,
                defaultTime = uiState.defaultOccurredTime,
                occurredAtError = validationError.fieldError(TransactionFormField.OCCURRED_AT),
                enabled = isFormEditable,
                onOccurredDateSelected = onOccurredDateSelected,
                onOccurredTimeSelected = onOccurredTimeSelected,
                onRefreshDefaultDateTime = onRefreshDefaultDateTime,
                noteText = uiState.form.noteText,
                onNoteChanged = onNoteChanged,
                onNoteFocusChanged = { isNoteFocused = it },
                onClearFocus = { focusManager.clearFocus() },
                onOccurredAtPositioned = { coords ->
                    fieldCoordinates[TransactionFormField.OCCURRED_AT] = coords
                }
            )
        }
    }

    if (accountPickerTarget != null && !uiState.isSubmitting) {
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
