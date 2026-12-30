package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.resolveCategoryName
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.ui.ltrIsolate
import com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormMapper

private const val SECTION_ANIMATION_DURATION_MS = 180

@Composable
fun TransferFeeSection(
    sourceAccount: AccountUiModel?,
    destinationAccount: AccountUiModel?,
    feeAmountText: String,
    selectedFeeCategoryId: String?,
    expenseCategories: List<CategoryUiModel>,
    isLoadingCategories: Boolean,
    feeReportingRateText: String,
    transferRateText: String,
    isAmountEntryEnabled: Boolean,
    isSubmitting: Boolean,
    isFeeAmountActive: Boolean,
    isFeeReportingRateActive: Boolean,
    feeAmountError: String?,
    feeCategoryError: String?,
    feeReportingRateError: String?,
    onFeeAmountClick: () -> Unit,
    onFeeCategorySelected: (String?) -> Unit,
    onFeeReportingRateClick: () -> Unit,
    onCopyTransferRate: () -> Unit,
    modifier: Modifier = Modifier,
    onFieldPositioned: (TransactionFormField, LayoutCoordinates) -> Unit = { _, _ -> }
) {
    val hasPositiveFee = TransactionFormMapper.isPositiveDecimalText(feeAmountText)
    val controlsEnabled = isAmountEntryEnabled && !isSubmitting
    val showFeeReportingRate = (hasPositiveFee || feeReportingRateError != null) &&
        sourceAccount != null &&
        sourceAccount.currencyCode != "EGP"
    val showExpandedFeeCategory = hasPositiveFee || feeCategoryError != null
    val showCopyTransferRate = showFeeReportingRate &&
        destinationAccount?.currencyCode == "EGP" &&
        transferRateText.isNotBlank()
    val selectedFeeCategory = expenseCategories.firstOrNull { it.id == selectedFeeCategoryId }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("transfer_fee_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.add_transaction_transfer_fee_section_title),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (sourceAccount != null) {
                val chargedToCd = stringResource(
                    R.string.add_transaction_transfer_fee_charged_to,
                    sourceAccount.name,
                    sourceAccount.currencyCode
                )
                Text(
                    text = stringResource(
                        R.string.add_transaction_transfer_fee_charged_to,
                        sourceAccount.name,
                        ltrIsolate(sourceAccount.currencyCode)
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .testTag("transfer_fee_charged_account")
                        .semantics { contentDescription = chargedToCd }
                )
            }
        }

        NumericInputRowCard(
            label = stringResource(R.string.add_transaction_transfer_fee_amount_label),
            value = feeAmountText,
            prefix = sourceAccount?.currencyCode,
            placeholder = "0.00",
            helperText = null,
            isActive = isFeeAmountActive && controlsEnabled,
            enabled = controlsEnabled,
            error = feeAmountError,
            errorTestTag = "transaction_transfer_fee_amount_error",
            fieldTestTag = "transaction_transfer_fee_amount",
            onClick = onFeeAmountClick,
            modifier = Modifier.onGloballyPositioned {
                onFieldPositioned(TransactionFormField.TRANSFER_FEE, it)
            }
        )

        if (!showExpandedFeeCategory && selectedFeeCategory != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .testTag("transfer_fee_collapsed_category_summary"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.add_transaction_transfer_fee_category_label),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = resolveCategoryName(selectedFeeCategory.id, selectedFeeCategory.name),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        AnimatedVisibility(
            visible = showFeeReportingRate,
            enter = expandVertically(tween(SECTION_ANIMATION_DURATION_MS)) +
                fadeIn(tween(SECTION_ANIMATION_DURATION_MS)),
            exit = shrinkVertically(tween(SECTION_ANIMATION_DURATION_MS)) +
                fadeOut(tween(SECTION_ANIMATION_DURATION_MS))
        ) {
            Column(
                modifier = Modifier.onGloballyPositioned {
                    onFieldPositioned(TransactionFormField.TRANSFER_FEE_REPORTING_RATE, it)
                },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (sourceAccount != null) {
                    NumericInputRowCard(
                        label = stringResource(R.string.add_transaction_transfer_fee_reporting_rate_label),
                        value = feeReportingRateText,
                        prefix = null,
                        placeholder = "0.00",
                        helperText = ltrIsolate(
                            stringResource(
                                R.string.add_transaction_transfer_fee_reporting_rate_helper,
                                sourceAccount.currencyCode
                            )
                        ),
                        isActive = isFeeReportingRateActive && controlsEnabled,
                        enabled = controlsEnabled,
                        error = feeReportingRateError,
                        errorTestTag = "transaction_transfer_fee_reporting_rate_error",
                        fieldTestTag = "transaction_transfer_fee_reporting_rate",
                        onClick = onFeeReportingRateClick
                    )
                    if (showCopyTransferRate) {
                        val copyCd =
                            stringResource(R.string.add_transaction_transfer_fee_copy_transfer_rate_cd)
                        Box(modifier = Modifier.fillMaxWidth()) {
                            TextButton(
                                onClick = onCopyTransferRate,
                                enabled = controlsEnabled,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 48.dp)
                                    .testTag("copy_transfer_rate_to_fee_button")
                                    .semantics { contentDescription = copyCd }
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.add_transaction_transfer_fee_copy_transfer_rate
                                    ),
                                    color = if (controlsEnabled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showExpandedFeeCategory,
            enter = expandVertically(tween(SECTION_ANIMATION_DURATION_MS)) +
                fadeIn(tween(SECTION_ANIMATION_DURATION_MS)),
            exit = shrinkVertically(tween(SECTION_ANIMATION_DURATION_MS)) +
                fadeOut(tween(SECTION_ANIMATION_DURATION_MS))
        ) {
            Column(
                modifier = Modifier.onGloballyPositioned {
                    onFieldPositioned(TransactionFormField.TRANSFER_FEE_CATEGORY, it)
                },
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.add_transaction_transfer_fee_category_label),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                if (isLoadingCategories && expenseCategories.isEmpty()) {
                    Text(
                        text = stringResource(R.string.add_transaction_loading_categories),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else if (expenseCategories.isEmpty()) {
                    Text(
                        text = stringResource(R.string.add_transaction_transfer_fee_no_expense_categories),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("transfer_fee_no_expense_categories")
                    )
                } else {
                    CategoryChipGrid(
                        categories = expenseCategories,
                        selectedCategoryId = selectedFeeCategoryId,
                        enabled = !isSubmitting,
                        testTagPrefix = "transfer_fee_category_",
                        onCategoryClick = { category, _ ->
                            onFeeCategorySelected(category.id)
                        }
                    )
                }
                if (feeCategoryError != null) {
                    Text(
                        text = feeCategoryError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .testTag("transaction_transfer_fee_category_error")
                            .semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
        }
    }
}
