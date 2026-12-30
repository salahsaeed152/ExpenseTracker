package com.ward.expensetracker.feature.reports.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.core.presentation.formatWholeNumber
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.feature.reports.domain.model.FinancialReport
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSpacing
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportSummaryCard(
    report: FinancialReport,
    locale: Locale,
    modifier: Modifier = Modifier
) {
    val summary = report.summary
    val netPrefix = when {
        summary.netEgp.minorUnits > 0L -> "+"
        else -> ""
    }
    val netFormatted = remember(summary.netEgp, netPrefix, locale) {
        MoneyFormatter.format(summary.netEgp, locale, prefix = netPrefix)
    }
    val incomeFormatted = remember(summary.totalIncomeEgp, locale) {
        MoneyFormatter.format(summary.totalIncomeEgp, locale, prefix = "+")
    }
    val expenseFormatted = remember(summary.totalExpenseEgp, locale) {
        MoneyFormatter.format(summary.totalExpenseEgp, locale, prefix = "-")
    }
    val countFormatted = remember(summary.transactionCount, locale) {
        formatWholeNumber(summary.transactionCount, locale)
    }
    val transferCountFormatted = remember(report.transferCountInPeriod, locale) {
        formatWholeNumber(report.transferCountInPeriod, locale)
    }

    val netColor = when {
        summary.netEgp.minorUnits > 0L -> MaterialTheme.colorScheme.primary
        summary.netEgp.minorUnits < 0L -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("reports_summary_card"),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppSpacing.Standard),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
            ) {
                Text(
                    text = stringResource(R.string.reports_summary_net_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Compact),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
                ) {
                    Surface(
                        shape = AppShapes.Control,
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.reports_summary_transaction_count,
                                summary.transactionCount,
                                countFormatted
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(
                                horizontal = AppSpacing.Small,
                                vertical = AppSpacing.Compact
                            )
                        )
                    }
                    if (report.transferCountInPeriod > 0) {
                        Surface(
                            shape = AppShapes.Control,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.testTag("reports_summary_transfer_count_badge")
                        ) {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.reports_summary_transfer_count,
                                    report.transferCountInPeriod,
                                    transferCountFormatted
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(
                                    horizontal = AppSpacing.Small,
                                    vertical = AppSpacing.Compact
                                )
                            )
                        }
                    }
                }
            }

            Text(
                text = ltrIsolate(netFormatted),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = netColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .semantics { contentDescription = netFormatted }
                    .testTag("reports_summary_net_value")
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Large),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
            ) {
                SummaryMetricColumn(
                    label = stringResource(R.string.reports_summary_income_label),
                    value = incomeFormatted,
                    valueColor = MaterialTheme.colorScheme.primary,
                    valueTag = "reports_summary_income_value"
                )
                SummaryMetricColumn(
                    label = stringResource(R.string.reports_summary_expense_label),
                    value = expenseFormatted,
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    valueTag = "reports_summary_expense_value"
                )
            }

            Text(
                text = stringResource(R.string.reports_summary_transfers_fees_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (report.usesForeignCurrency) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reports_fx_disclosure"),
                    shape = AppShapes.Control,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = stringResource(R.string.reports_fx_historical_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(
                            horizontal = AppSpacing.Intermediate,
                            vertical = AppSpacing.Small
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricColumn(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    valueTag: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = ltrIsolate(value),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .semantics { contentDescription = value }
                .testTag(valueTag)
        )
    }
}
