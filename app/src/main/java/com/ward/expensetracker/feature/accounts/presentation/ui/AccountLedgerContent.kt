package com.ward.expensetracker.feature.accounts.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.core.presentation.localizedDateFormatter
import com.ward.expensetracker.core.presentation.localizedTimeFormatter
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerEntryUiModel
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerFilter
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerMapper
import com.ward.expensetracker.feature.accounts.presentation.ui.components.OpeningBalanceLedgerRow
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountLedgerObservationError
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountLedgerUiState
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTypeFilter
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransactionHistoryRow
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountLedgerContent(
    uiState: AccountLedgerUiState,
    onBack: () -> Unit,
    onTypeFilterSelected: (TransactionHistoryTypeFilter) -> Unit,
    onShowVoidedChanged: (Boolean) -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    onDismissObservationError: () -> Unit,
    onDismissAccountsObservationError: () -> Unit,
    onDismissOpeningBalancesObservationError: () -> Unit,
    onDismissCategoriesObservationError: () -> Unit,
    onTransactionClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalLocale.current.platformLocale
    val zoneId = ZoneId.systemDefault()
    val dateFormatter = remember(locale, zoneId) {
        localizedDateFormatter(locale, zoneId, FormatStyle.LONG)
    }
    val timeFormatter = remember(locale, zoneId) {
        localizedTimeFormatter(locale, zoneId, FormatStyle.SHORT)
    }
    val dateGroups = remember(uiState.entries, zoneId) {
        AccountLedgerMapper.groupByLocalDate(uiState.entries, zoneId)
    }
    val today = LocalDate.now(zoneId)
    val yesterday = today.minusDays(1)
    val hasActiveFilters = uiState.filter != AccountLedgerFilter()

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            AccountLedgerHeader(
                accountName = uiState.accountName,
                currencyCode = uiState.currency?.code,
                onBack = onBack
            )

            AccountLedgerSummaryCard(uiState = uiState)

            AccountLedgerFilterBar(
                selectedType = uiState.filter.type,
                showVoided = uiState.filter.showVoided,
                onTypeFilterSelected = onTypeFilterSelected,
                onShowVoidedChanged = onShowVoidedChanged
            )

            if (uiState.isLoading && uiState.hasObservedTransactions) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("account_ledger_reloading_indicator"),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            when {
                uiState.isAccountMissing -> {
                    AccountLedgerMissingState(
                        onBack = onBack,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }

                uiState.isLoading && !uiState.hasObservedAccounts -> {
                    AccountLedgerLoadingState(modifier = Modifier.weight(1f).fillMaxWidth())
                }

                uiState.accountsObservationError != null && !uiState.hasObservedAccounts -> {
                    AccountLedgerFullErrorState(
                        error = uiState.accountsObservationError,
                        onRetry = onRetry,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        uiState.observationError?.let {
                            item(key = "ledger_error_banner") {
                                LedgerStatusBanner(
                                    message = stringResource(R.string.account_ledger_error_transactions),
                                    onRetry = onRetry,
                                    onDismiss = onDismissObservationError,
                                    bannerTestTag = "account_ledger_observation_error_banner",
                                    retryTestTag = "account_ledger_observation_retry_button"
                                )
                            }
                        }

                        uiState.accountsObservationError?.let {
                            item(key = "accounts_error_banner") {
                                LedgerStatusBanner(
                                    message = stringResource(R.string.account_ledger_error_accounts),
                                    onRetry = onRetry,
                                    onDismiss = onDismissAccountsObservationError,
                                    bannerTestTag = "account_ledger_accounts_error_banner",
                                    retryTestTag = "account_ledger_accounts_retry_button"
                                )
                            }
                        }

                        uiState.openingBalancesObservationError?.let {
                            item(key = "opening_balances_error_banner") {
                                LedgerStatusBanner(
                                    message = stringResource(R.string.account_ledger_error_opening_balances),
                                    onRetry = onRetry,
                                    onDismiss = onDismissOpeningBalancesObservationError,
                                    bannerTestTag = "account_ledger_opening_balances_error_banner",
                                    retryTestTag = "account_ledger_opening_balances_retry_button"
                                )
                            }
                        }

                        uiState.categoriesObservationError?.let {
                            item(key = "categories_error_banner") {
                                LedgerStatusBanner(
                                    message = stringResource(R.string.account_ledger_error_categories),
                                    onRetry = onRetry,
                                    onDismiss = onDismissCategoriesObservationError,
                                    bannerTestTag = "account_ledger_categories_error_banner",
                                    retryTestTag = "account_ledger_categories_retry_button"
                                )
                            }
                        }

                        if (dateGroups.isEmpty()) {
                            item(key = "empty_state") {
                                AccountLedgerEmptyState(
                                    hasActiveFilters = hasActiveFilters,
                                    onClearFilters = onClearFilters
                                )
                            }
                        } else {
                            dateGroups.forEach { group ->
                                item(key = "date_header_${group.date}") {
                                    Text(
                                        text = formatDateHeader(
                                            date = group.date,
                                            today = today,
                                            yesterday = yesterday,
                                            formatter = dateFormatter
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .padding(top = 4.dp)
                                            .testTag("account_ledger_date_header_${group.date}")
                                    )
                                }

                                item(key = "date_card_${group.date}") {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            group.entries.forEachIndexed { index, entry ->
                                                when (entry) {
                                                    is AccountLedgerEntryUiModel.TransactionEntry -> {
                                                        TransactionHistoryRow(
                                                            item = entry.item,
                                                            timeFormatter = timeFormatter,
                                                            onClick = onTransactionClick
                                                        )
                                                    }
                                                    is AccountLedgerEntryUiModel.OpeningBalanceEntry -> {
                                                        OpeningBalanceLedgerRow(
                                                            entry = entry,
                                                            timeFormatter = timeFormatter
                                                        )
                                                    }
                                                }
                                                if (index < group.entries.lastIndex) {
                                                    HorizontalDivider(
                                                        modifier = Modifier.padding(horizontal = 16.dp),
                                                        color = MaterialTheme.colorScheme.outlineVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountLedgerHeader(
    accountName: String?,
    currencyCode: String?,
    onBack: () -> Unit
) {
    val titleText = if (accountName != null && currencyCode != null) {
        "$accountName · ${ltrIsolate(currencyCode)}"
    } else {
        accountName ?: stringResource(R.string.account_ledger_title)
    }

    val titleCd = if (accountName != null && currencyCode != null) {
        "$accountName · $currencyCode"
    } else {
        accountName ?: stringResource(R.string.account_ledger_title)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(
            onClick = onBack,
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("account_ledger_back_button")
        ) {
            Text(text = stringResource(R.string.account_ledger_action_back))
        }
        Text(
            text = titleText,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = titleCd }
                .testTag("account_ledger_header_title")
        )
    }
}

@Composable
private fun AccountLedgerSummaryCard(uiState: AccountLedgerUiState) {
    val locale = LocalLocale.current.platformLocale
    val currentBalanceText = remember(uiState.currentBalance, uiState.currentBalanceDisplay, locale) {
        uiState.currentBalance?.let { money ->
            MoneyFormatter.format(money.minorUnits, money.currency, locale)
        } ?: uiState.currentBalanceDisplay
    }
    val openingBalanceSummaryText = remember(uiState.openingBalanceSummary, locale) {
        uiState.openingBalanceSummary?.let { summary ->
            val prefix = if (summary.amount.minorUnits > 0L) "+" else ""
            MoneyFormatter.format(summary.amount.minorUnits, summary.amount.currency, locale, prefix = prefix)
        } ?: uiState.openingBalanceSummary?.formattedAmount
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("account_ledger_summary_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.account_ledger_current_balance_label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val unavailableText = stringResource(R.string.account_ledger_balance_unavailable)
            val balanceCd = currentBalanceText ?: unavailableText
            Text(
                text = currentBalanceText?.let(::ltrIsolate) ?: unavailableText,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .semantics { contentDescription = balanceCd }
                    .testTag("account_ledger_current_balance_text")
            )
            uiState.openingBalanceSummary?.let { summary ->
                val summaryText = openingBalanceSummaryText ?: summary.formattedAmount
                val summaryCd = stringResource(
                    R.string.account_ledger_opening_summary_label,
                    summaryText
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        R.string.account_ledger_opening_summary_label,
                        ltrIsolate(summaryText)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .semantics { contentDescription = summaryCd }
                        .testTag("account_ledger_opening_summary_text")
                )
            }
            if (uiState.currentBalanceDisplay == null && !uiState.isLoading) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.account_ledger_balance_unverified_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("account_ledger_unverified_hint")
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountLedgerFilterBar(
    selectedType: TransactionHistoryTypeFilter,
    showVoided: Boolean,
    onTypeFilterSelected: (TransactionHistoryTypeFilter) -> Unit,
    onShowVoidedChanged: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LedgerTypeChip(
                label = stringResource(R.string.transactions_filter_all),
                selected = selectedType == TransactionHistoryTypeFilter.ALL,
                onClick = { onTypeFilterSelected(TransactionHistoryTypeFilter.ALL) },
                testTag = "account_ledger_filter_type_all"
            )
            LedgerTypeChip(
                label = stringResource(R.string.transactions_filter_income),
                selected = selectedType == TransactionHistoryTypeFilter.INCOME,
                onClick = { onTypeFilterSelected(TransactionHistoryTypeFilter.INCOME) },
                testTag = "account_ledger_filter_type_income"
            )
            LedgerTypeChip(
                label = stringResource(R.string.transactions_filter_expenses),
                selected = selectedType == TransactionHistoryTypeFilter.EXPENSES,
                onClick = { onTypeFilterSelected(TransactionHistoryTypeFilter.EXPENSES) },
                testTag = "account_ledger_filter_type_expenses"
            )
            LedgerTypeChip(
                label = stringResource(R.string.transactions_filter_transfers),
                selected = selectedType == TransactionHistoryTypeFilter.TRANSFERS,
                onClick = { onTypeFilterSelected(TransactionHistoryTypeFilter.TRANSFERS) },
                testTag = "account_ledger_filter_type_transfers"
            )
        }

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = showVoided,
                onClick = { onShowVoidedChanged(!showVoided) },
                label = { Text(text = stringResource(R.string.transactions_filter_show_voided)) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("account_ledger_filter_show_voided_chip")
            )
        }
    }
}

@Composable
private fun LedgerTypeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label, maxLines = 1) },
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .testTag(testTag)
    )
}

@Composable
private fun AccountLedgerEmptyState(
    hasActiveFilters: Boolean,
    onClearFilters: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("account_ledger_empty_state"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(
                    if (hasActiveFilters) {
                        R.string.account_ledger_filtered_empty_title
                    } else {
                        R.string.account_ledger_empty_title
                    }
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(
                    if (hasActiveFilters) {
                        R.string.account_ledger_filtered_empty_message
                    } else {
                        R.string.account_ledger_empty_message
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (hasActiveFilters) {
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = onClearFilters,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("account_ledger_empty_reset_filters_button")
                ) {
                    Text(text = stringResource(R.string.transactions_filter_reset))
                }
            }
        }
    }
}

@Composable
private fun AccountLedgerMissingState(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(24.dp)
            .testTag("account_ledger_missing_state"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.account_ledger_missing_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onBack,
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("account_ledger_missing_back_button")
        ) {
            Text(text = stringResource(R.string.account_ledger_action_back))
        }
    }
}

@Composable
private fun AccountLedgerLoadingState(modifier: Modifier = Modifier) {
    val loadingDescription = stringResource(R.string.account_ledger_loading_cd)
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier
                .semantics { contentDescription = loadingDescription }
                .testTag("account_ledger_loading_indicator"),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun AccountLedgerFullErrorState(
    error: AccountLedgerObservationError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(24.dp)
            .testTag("account_ledger_full_error_state"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(observationErrorMessageRes(error)),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("account_ledger_full_retry_button")
        ) {
            Text(text = stringResource(R.string.transactions_action_retry))
        }
    }
}

@Composable
private fun LedgerStatusBanner(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    bannerTestTag: String,
    retryTestTag: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(bannerTestTag),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            TextButton(
                onClick = onRetry,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag(retryTestTag)
            ) {
                Text(text = stringResource(R.string.transactions_action_retry))
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(text = stringResource(R.string.transactions_action_dismiss))
            }
        }
    }
}

private fun observationErrorMessageRes(error: AccountLedgerObservationError): Int = when (error) {
    AccountLedgerObservationError.Unexpected -> R.string.account_ledger_error_load
    AccountLedgerObservationError.InconsistentTransferFee -> R.string.account_ledger_error_inconsistent_fee
    AccountLedgerObservationError.CalculationFailed -> R.string.account_ledger_error_calculation_failed
}

@Composable
private fun formatDateHeader(
    date: LocalDate,
    today: LocalDate,
    yesterday: LocalDate,
    formatter: DateTimeFormatter
): String = when (date) {
    today -> stringResource(R.string.transactions_date_today)
    yesterday -> stringResource(R.string.transactions_date_yesterday)
    else -> formatter.format(date)
}
