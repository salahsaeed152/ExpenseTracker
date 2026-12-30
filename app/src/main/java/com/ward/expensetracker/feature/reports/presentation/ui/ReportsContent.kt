package com.ward.expensetracker.feature.reports.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import com.ward.expensetracker.core.presentation.localizedDateFormatter
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriodPreset
import com.ward.expensetracker.feature.reports.presentation.ui.components.ReportAccountBreakdownCard
import com.ward.expensetracker.feature.reports.presentation.ui.components.ReportCategoryBreakdownCard
import com.ward.expensetracker.feature.reports.presentation.ui.components.ReportCurrencyBreakdownCard
import com.ward.expensetracker.feature.reports.presentation.ui.components.ReportDateRangePickerDialog
import com.ward.expensetracker.feature.reports.presentation.ui.components.ReportPeriodSelector
import com.ward.expensetracker.feature.reports.presentation.ui.components.ReportSummaryCard
import com.ward.expensetracker.feature.reports.presentation.ui.components.ReportTrendChartCard
import com.ward.expensetracker.feature.reports.presentation.viewmodel.BalancesWarningKind
import com.ward.expensetracker.feature.reports.presentation.viewmodel.ReportCategoryTab
import com.ward.expensetracker.feature.reports.presentation.viewmodel.ReportsObservationError
import com.ward.expensetracker.feature.reports.presentation.viewmodel.ReportsUiState
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSize
import com.ward.expensetracker.ui.theme.AppSpacing
import java.time.format.FormatStyle

private val ReportsContentMaxWidth = 600.dp

@Composable
fun ReportsContent(
    uiState: ReportsUiState,
    onSelectPreset: (ReportPeriodPreset) -> Unit,
    onSelectCustomRange: (Long, Long) -> Unit,
    onDismissCustomDatePicker: () -> Unit,
    onStepPrevious: () -> Unit,
    onStepNext: () -> Unit,
    onSelectCategoryTab: (ReportCategoryTab) -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onDismissBalancesWarning: () -> Unit,
    onAddTransaction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalLocale.current.platformLocale
    val zoneId = uiState.period.zoneId
    val dateFormatter = remember(locale, zoneId) {
        localizedDateFormatter(
            locale = locale,
            zoneId = zoneId,
            style = FormatStyle.MEDIUM
        )
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background
    ) { contentPadding ->
        when {
            uiState.isLoading && !uiState.hasReport -> {
                ReportsLoadingState(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                )
            }

            uiState.observationError != null && !uiState.hasReport -> {
                ReportsFullErrorState(
                    error = uiState.observationError,
                    onRetry = onRetry,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                )
            }

            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = ReportsContentMaxWidth)
                            .fillMaxSize()
                            .testTag("reports_list"),
                        contentPadding = PaddingValues(
                            start = AppSpacing.Standard,
                            end = AppSpacing.Standard,
                            top = AppSpacing.Standard,
                            bottom = 88.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
                    ) {
                        item(key = "header") {
                            ReportsHeader()
                        }

                        item(key = "period_selector") {
                            ReportPeriodSelector(
                                period = uiState.period,
                                locale = locale,
                                onSelectPreset = onSelectPreset,
                                onStepPrevious = onStepPrevious,
                                onStepNext = onStepNext
                            )
                        }

                        if (uiState.isRecalculating) {
                            item(key = "recalculating_indicator") {
                                val recalculatingCd = stringResource(R.string.reports_loading_cd)
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics { contentDescription = recalculatingCd }
                                        .testTag("reports_recalculating_indicator"),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        uiState.observationError?.let { error ->
                            item(key = "observation_error") {
                                val message = if (uiState.isReportStale) {
                                    "${errorMessage(error)} ${stringResource(R.string.reports_stale_data_note)}"
                                } else {
                                    errorMessage(error)
                                }
                                ReportsBanner(
                                    message = message,
                                    isError = true,
                                    bannerTag = "reports_observation_error_banner",
                                    retryTag = "reports_banner_retry_button",
                                    onRetry = onRetry,
                                    onDismiss = onDismissError
                                )
                            }
                        }

                        uiState.balancesWarning?.let { warningKind ->
                            item(key = "balances_warning") {
                                val message = when (warningKind) {
                                    BalancesWarningKind.DATA_INTEGRITY ->
                                        stringResource(R.string.reports_warning_balances_integrity)
                                }
                                ReportsBanner(
                                    message = message,
                                    isError = false,
                                    bannerTag = "reports_balances_warning_banner",
                                    retryTag = "reports_balances_retry_button",
                                    onRetry = onRetry,
                                    onDismiss = onDismissBalancesWarning
                                )
                            }
                        }

                        val report = uiState.report
                        if (report != null) {
                            if (report.isEmptyPeriod) {
                                item(key = "empty_period") {
                                    ReportsEmptyPeriodCard(onAddTransaction = onAddTransaction)
                                }
                            } else {
                                item(key = "summary") {
                                    ReportSummaryCard(
                                        report = report,
                                        locale = locale
                                    )
                                }

                                if (report.summary.currencyBreakdown.isNotEmpty()) {
                                    item(key = "currency_breakdown") {
                                        ReportCurrencyBreakdownCard(
                                            currencyBreakdown = report.summary.currencyBreakdown,
                                            locale = locale
                                        )
                                    }
                                }

                                item(key = "category_breakdown") {
                                    ReportCategoryBreakdownCard(
                                        report = report,
                                        selectedTab = uiState.selectedCategoryTab,
                                        locale = locale,
                                        onSelectTab = onSelectCategoryTab
                                    )
                                }

                                item(key = "trends") {
                                    ReportTrendChartCard(
                                        period = report.period,
                                        trends = report.trends,
                                        hasRoundingDiff = report.hasTrendRoundingDiff,
                                        locale = locale
                                    )
                                }
                            }

                            if (report.accountSummaries.isNotEmpty()) {
                                item(key = "account_breakdown") {
                                    ReportAccountBreakdownCard(
                                        accountSummaries = report.accountSummaries,
                                        endDateLabel = dateFormatter.format(report.period.endDate),
                                        balancesAvailable = report.balancesSnapshot != null,
                                        locale = locale
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.showCustomDatePicker) {
        ReportDateRangePickerDialog(
            initialPeriod = uiState.period,
            onConfirm = onSelectCustomRange,
            onDismiss = onDismissCustomDatePicker
        )
    }
}

@Composable
private fun ReportsHeader() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
    ) {
        Text(
            text = stringResource(R.string.reports_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = stringResource(R.string.reports_subtitle_base_egp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ReportsEmptyPeriodCard(
    onAddTransaction: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reports_empty_state"),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppSpacing.Large),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
        ) {
            Text(
                text = stringResource(R.string.reports_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.reports_empty_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(AppSpacing.Compact))
            Button(
                onClick = onAddTransaction,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("reports_empty_add_transaction_button")
            ) {
                Text(text = stringResource(R.string.home_quick_add_transaction))
            }
        }
    }
}

@Composable
private fun ReportsLoadingState(modifier: Modifier = Modifier) {
    val loadingCd = stringResource(R.string.reports_loading_cd)
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier
                .semantics { contentDescription = loadingCd }
                .testTag("reports_loading_indicator"),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun ReportsFullErrorState(
    error: ReportsObservationError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(AppSpacing.Large),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = errorMessage(error),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(AppSpacing.Intermediate))
        Button(
            onClick = onRetry,
            modifier = Modifier
                .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                .testTag("reports_retry_button")
        ) {
            Text(text = stringResource(R.string.home_action_retry))
        }
    }
}

@Composable
private fun ReportsBanner(
    message: String,
    isError: Boolean,
    bannerTag: String,
    retryTag: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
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
            .testTag(bannerTag),
        shape = AppShapes.Control,
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = AppSpacing.Standard,
                    end = AppSpacing.Standard,
                    top = AppSpacing.Intermediate,
                    bottom = AppSpacing.Small
                ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
        ) {
            Text(
                text = message,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = contentColor
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                        .testTag(retryTag)
                ) {
                    Text(
                        text = stringResource(R.string.home_action_retry),
                        color = contentColor
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = AppSize.MinTouchTarget)
                ) {
                    Text(
                        text = stringResource(R.string.home_action_dismiss),
                        color = contentColor
                    )
                }
            }
        }
    }
}

@Composable
private fun errorMessage(error: ReportsObservationError): String = when (error) {
    ReportsObservationError.INCONSISTENT_TRANSFER_FEE ->
        stringResource(R.string.reports_error_inconsistent_fee)
    ReportsObservationError.DUPLICATE_ENTRY ->
        stringResource(R.string.reports_error_duplicate_entry)
    ReportsObservationError.OVERFLOW ->
        stringResource(R.string.reports_error_overflow)
    ReportsObservationError.UNEXPECTED ->
        stringResource(R.string.reports_error_load)
}
