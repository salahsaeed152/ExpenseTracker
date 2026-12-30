package com.ward.expensetracker.feature.reports.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.core.presentation.localizedName
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.PeriodCurrencyTotals
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSpacing
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportCurrencyBreakdownCard(
    currencyBreakdown: Map<Currency, PeriodCurrencyTotals>,
    locale: Locale,
    modifier: Modifier = Modifier
) {
    val entries = remember(currencyBreakdown) {
        currencyBreakdown.entries.sortedBy { it.key.ordinal }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("reports_currency_breakdown_card"),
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
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)) {
                Text(
                    text = stringResource(R.string.reports_currency_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.reports_currency_section_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            entries.forEachIndexed { index, (currency, totals) ->
                val incomeText = remember(totals.totalIncome, locale) {
                    MoneyFormatter.format(totals.totalIncome, locale, prefix = "+")
                }
                val expenseText = remember(totals.totalExpense, locale) {
                    MoneyFormatter.format(totals.totalExpense, locale, prefix = "-")
                }
                val netPrefix = if (totals.net.minorUnits > 0L) "+" else ""
                val netText = remember(totals.net, netPrefix, locale) {
                    MoneyFormatter.format(totals.net, locale, prefix = netPrefix)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reports_currency_row_${currency.code}"),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = AppShapes.Control,
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = ltrIsolate(currency.code),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(
                                            horizontal = AppSpacing.Small,
                                            vertical = AppSpacing.Compact
                                        )
                                        .semantics { contentDescription = currency.code }
                                )
                            }
                            Text(
                                text = currency.localizedName(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = ltrIsolate(netText),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                totals.net.minorUnits > 0L -> MaterialTheme.colorScheme.primary
                                totals.net.minorUnits < 0L -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(start = AppSpacing.Small)
                                .semantics { contentDescription = netText }
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Standard),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
                    ) {
                        Text(
                            text = stringResource(R.string.reports_currency_income_inline, ltrIsolate(incomeText)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.reports_currency_expense_inline, ltrIsolate(expenseText)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (index < entries.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}
