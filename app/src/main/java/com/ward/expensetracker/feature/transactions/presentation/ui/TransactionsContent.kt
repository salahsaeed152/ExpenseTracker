package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.formatWholeNumber
import com.ward.expensetracker.core.presentation.localizedDateFormatter
import com.ward.expensetracker.core.presentation.localizedTimeFormatter
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryFilter
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryMapper
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTypeFilter
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransactionHistoryRow
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionAccountFilterOption
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionsUiState
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun TransactionsContent(
    uiState: TransactionsUiState,
    onTypeFilterSelected: (TransactionHistoryTypeFilter) -> Unit,
    onAccountFilterSelected: (String?) -> Unit,
    onShowVoidedChanged: (Boolean) -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    onDismissObservationError: () -> Unit,
    onDismissAccountsObservationError: () -> Unit,
    onDismissCategoriesObservationError: () -> Unit,
    onTransactionClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalLocale.current.platformLocale
    val zoneId = ZoneId.systemDefault()
    val dateFormatter = remember(locale, zoneId) {
        localizedDateFormatter(
            locale = locale,
            zoneId = zoneId,
            style = FormatStyle.LONG
        )
    }
    val timeFormatter = remember(locale, zoneId) {
        localizedTimeFormatter(
            locale = locale,
            zoneId = zoneId,
            style = FormatStyle.SHORT
        )
    }
    val dateGroups = remember(uiState.transactions, zoneId) {
        TransactionHistoryMapper.groupByLocalDate(uiState.transactions, zoneId)
    }
    val today = LocalDate.now(zoneId)
    val yesterday = today.minusDays(1)
    val hasActiveFilters = uiState.filter != TransactionHistoryFilter()

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            TransactionsHeader(
                count = uiState.transactions.size,
                locale = locale,
                hasObservedTransactions = uiState.hasObservedTransactions,
                hasActiveFilters = hasActiveFilters,
                onClearFilters = onClearFilters
            )

            TransactionsFilterBar(
                selectedType = uiState.filter.type,
                selectedAccountId = uiState.filter.accountId,
                showVoided = uiState.filter.showVoided,
                accountOptions = uiState.accountFilterOptions,
                onTypeFilterSelected = onTypeFilterSelected,
                onAccountFilterSelected = onAccountFilterSelected,
                onShowVoidedChanged = onShowVoidedChanged
            )

            if (uiState.isLoading && uiState.hasObservedTransactions) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transactions_reloading_indicator"),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            when {
                uiState.isLoading && !uiState.hasObservedTransactions -> {
                    TransactionsLoadingState(modifier = Modifier.weight(1f).fillMaxWidth())
                }

                uiState.observationError != null && !uiState.hasObservedTransactions && uiState.transactions.isEmpty() -> {
                    TransactionsFullErrorState(
                        onRetry = onRetry,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }

                !uiState.hasObservedTransactions -> {
                    TransactionsFullErrorState(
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
                            bottom = 88.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        uiState.observationError?.let {
                            item(key = "transactions_error_banner") {
                                TransactionsStatusBanner(
                                    message = stringResource(R.string.transactions_error_title),
                                    isError = true,
                                    onRetry = onRetry,
                                    onDismiss = onDismissObservationError,
                                    bannerTestTag = "transactions_observation_error_banner",
                                    retryTestTag = "transactions_observation_retry_button"
                                )
                            }
                        }

                        uiState.accountsObservationError?.let {
                            item(key = "accounts_error_banner") {
                                TransactionsStatusBanner(
                                    message = stringResource(R.string.transactions_error_accounts),
                                    isError = false,
                                    onRetry = onRetry,
                                    onDismiss = onDismissAccountsObservationError,
                                    bannerTestTag = "transactions_accounts_error_banner",
                                    retryTestTag = "transactions_accounts_retry_button"
                                )
                            }
                        }

                        uiState.categoriesObservationError?.let {
                            item(key = "categories_error_banner") {
                                TransactionsStatusBanner(
                                    message = stringResource(R.string.transactions_error_categories),
                                    isError = false,
                                    onRetry = onRetry,
                                    onDismiss = onDismissCategoriesObservationError,
                                    bannerTestTag = "transactions_categories_error_banner",
                                    retryTestTag = "transactions_categories_retry_button"
                                )
                            }
                        }

                        if (dateGroups.isEmpty()) {
                            item(key = "empty_state") {
                                TransactionsEmptyState(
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
                                            .testTag("transactions_date_header_${group.date}")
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
                                            group.items.forEachIndexed { index, item ->
                                                TransactionHistoryRow(
                                                    item = item,
                                                    timeFormatter = timeFormatter,
                                                    onClick = onTransactionClick
                                                )
                                                if (index < group.items.lastIndex) {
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
private fun TransactionsHeader(
    count: Int,
    locale: java.util.Locale,
    hasObservedTransactions: Boolean,
    hasActiveFilters: Boolean,
    onClearFilters: () -> Unit
) {
    val formattedCount = remember(count, locale) { formatWholeNumber(count, locale) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.transactions_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (hasObservedTransactions) {
                Text(
                    text = pluralStringResource(R.plurals.transactions_summary_count, count, formattedCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("transactions_summary_count")
                )
            }
        }
        if (hasActiveFilters) {
            TextButton(
                onClick = onClearFilters,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("transactions_reset_filters_button")
            ) {
                Text(text = stringResource(R.string.transactions_filter_reset))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransactionsFilterBar(
    selectedType: TransactionHistoryTypeFilter,
    selectedAccountId: String?,
    showVoided: Boolean,
    accountOptions: List<TransactionAccountFilterOption>,
    onTypeFilterSelected: (TransactionHistoryTypeFilter) -> Unit,
    onAccountFilterSelected: (String?) -> Unit,
    onShowVoidedChanged: (Boolean) -> Unit
) {
    var accountMenuExpanded by remember { mutableStateOf(false) }
    val selectedAccountOption = accountOptions.firstOrNull { it.id == selectedAccountId }
    val accountChipLabel = if (selectedAccountOption == null) {
        stringResource(R.string.transactions_filter_all_accounts)
    } else {
        val accountName = if (selectedAccountOption.isArchived) {
            stringResource(R.string.transactions_account_archived_suffix, selectedAccountOption.name)
        } else {
            selectedAccountOption.name
        }
        stringResource(R.string.transactions_filter_account_label, accountName)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TypeChip(
                label = stringResource(R.string.transactions_filter_all),
                selected = selectedType == TransactionHistoryTypeFilter.ALL,
                onClick = { onTypeFilterSelected(TransactionHistoryTypeFilter.ALL) },
                testTag = "transactions_filter_type_all"
            )
            TypeChip(
                label = stringResource(R.string.transactions_filter_income),
                selected = selectedType == TransactionHistoryTypeFilter.INCOME,
                onClick = { onTypeFilterSelected(TransactionHistoryTypeFilter.INCOME) },
                testTag = "transactions_filter_type_income"
            )
            TypeChip(
                label = stringResource(R.string.transactions_filter_expenses),
                selected = selectedType == TransactionHistoryTypeFilter.EXPENSES,
                onClick = { onTypeFilterSelected(TransactionHistoryTypeFilter.EXPENSES) },
                testTag = "transactions_filter_type_expenses"
            )
            TypeChip(
                label = stringResource(R.string.transactions_filter_transfers),
                selected = selectedType == TransactionHistoryTypeFilter.TRANSFERS,
                onClick = { onTypeFilterSelected(TransactionHistoryTypeFilter.TRANSFERS) },
                testTag = "transactions_filter_type_transfers"
            )
        }

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box {
                FilterChip(
                    selected = selectedAccountId != null,
                    onClick = { accountMenuExpanded = true },
                    label = {
                        Text(
                            text = accountChipLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("transactions_filter_account_chip")
                )

                DropdownMenu(
                    expanded = accountMenuExpanded,
                    onDismissRequest = { accountMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.transactions_filter_all_accounts)) },
                        onClick = {
                            accountMenuExpanded = false
                            onAccountFilterSelected(null)
                        },
                        modifier = Modifier.testTag("transactions_account_option_all")
                    )
                    accountOptions.forEach { option ->
                        val optionText = if (option.isArchived) {
                            stringResource(R.string.transactions_account_archived_suffix, option.name)
                        } else {
                            option.name
                        }
                        val optionDescription = "$optionText · ${option.currency.code}"
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "$optionText · ${ltrIsolate(option.currency.code)}",
                                    modifier = Modifier.semantics {
                                        contentDescription = optionDescription
                                    }
                                )
                            },
                            onClick = {
                                accountMenuExpanded = false
                                onAccountFilterSelected(option.id)
                            },
                            modifier = Modifier.testTag("transactions_account_option_${option.id}")
                        )
                    }
                }
            }

            FilterChip(
                selected = showVoided,
                onClick = { onShowVoidedChanged(!showVoided) },
                label = {
                    Text(text = stringResource(R.string.transactions_filter_show_voided))
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("transactions_filter_show_voided_chip")
            )
        }
    }
}

@Composable
private fun TypeChip(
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
private fun TransactionsEmptyState(
    hasActiveFilters: Boolean,
    onClearFilters: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transactions_empty_state"),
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
                        R.string.transactions_filtered_empty_title
                    } else {
                        R.string.transactions_empty_title
                    }
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(
                    if (hasActiveFilters) {
                        R.string.transactions_filtered_empty_message
                    } else {
                        R.string.transactions_empty_message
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
                        .testTag("transactions_empty_reset_filters_button")
                ) {
                    Text(text = stringResource(R.string.transactions_filter_reset))
                }
            }
        }
    }
}

@Composable
private fun TransactionsLoadingState(modifier: Modifier = Modifier) {
    val loadingDescription = stringResource(R.string.transactions_loading_cd)
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier
                .semantics { contentDescription = loadingDescription }
                .testTag("transactions_loading_indicator"),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun TransactionsFullErrorState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(24.dp)
            .testTag("transactions_full_error_state"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.transactions_error_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("transactions_full_retry_button")
        ) {
            Text(text = stringResource(R.string.transactions_action_retry))
        }
    }
}

@Composable
private fun TransactionsStatusBanner(
    message: String,
    isError: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    bannerTestTag: String,
    retryTestTag: String
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(bannerTestTag),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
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
                color = contentColor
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
