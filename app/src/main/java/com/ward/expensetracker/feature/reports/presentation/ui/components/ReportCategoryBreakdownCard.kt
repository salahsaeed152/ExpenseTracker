package com.ward.expensetracker.feature.reports.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.core.presentation.formatDecimalNumber
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.core.presentation.resolveCategoryName
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.reports.domain.model.CategoryBreakdownItem
import com.ward.expensetracker.feature.reports.domain.model.FinancialReport
import com.ward.expensetracker.feature.reports.presentation.viewmodel.ReportCategoryTab
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSize
import com.ward.expensetracker.ui.theme.AppSpacing
import java.math.BigDecimal
import java.util.Locale

private val TinyPercentageThreshold = BigDecimal("0.1")

@Composable
internal fun ReportCategoryBreakdownCard(
    report: FinancialReport,
    selectedTab: ReportCategoryTab,
    locale: Locale,
    onSelectTab: (ReportCategoryTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val items = if (selectedTab == ReportCategoryTab.EXPENSE) {
        report.expenseByCategory
    } else {
        report.incomeByCategory
    }
    val hasRoundingDiff = if (selectedTab == ReportCategoryTab.EXPENSE) {
        report.hasExpenseCategoryRoundingDiff || report.hasExpensePercentageRoundingDiff
    } else {
        report.hasIncomeCategoryRoundingDiff || report.hasIncomePercentageRoundingDiff
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("reports_category_card"),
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
            Text(
                text = stringResource(R.string.reports_category_section_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val tabs = ReportCategoryTab.entries
                tabs.forEachIndexed { index, tab ->
                    val label = stringResource(
                        if (tab == ReportCategoryTab.EXPENSE) R.string.reports_category_tab_expenses
                        else R.string.reports_category_tab_income
                    )
                    SegmentedButton(
                        selected = selectedTab == tab,
                        onClick = { onSelectTab(tab) },
                        shape = SegmentedButtonDefaults.itemShape(index, tabs.size),
                        modifier = Modifier
                            .heightIn(min = AppSize.MinTouchTarget)
                            .testTag("reports_category_tab_${tab.name.lowercase()}"),
                        label = {
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }

            if (items.isEmpty()) {
                Text(
                    text = stringResource(
                        if (selectedTab == ReportCategoryTab.EXPENSE) R.string.reports_category_empty_expenses
                        else R.string.reports_category_empty_income
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("reports_category_empty")
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)) {
                    items.forEach { item ->
                        CategoryBreakdownRow(
                            item = item,
                            isExpense = selectedTab == ReportCategoryTab.EXPENSE,
                            locale = locale
                        )
                    }
                }

                if (hasRoundingDiff) {
                    Text(
                        text = stringResource(R.string.reports_rounding_diff_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("reports_category_rounding_note")
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryBreakdownRow(
    item: CategoryBreakdownItem,
    isExpense: Boolean,
    locale: Locale
) {
    val label = when {
        item.categoryId == null -> stringResource(R.string.reports_category_uncategorized_income)
        item.categoryName != null -> {
            val localized = resolveCategoryName(item.categoryId, item.categoryName)
            if (item.isArchived) {
                stringResource(R.string.transactions_category_archived_suffix, localized)
            } else {
                localized
            }
        }
        else -> stringResource(R.string.reports_category_unavailable)
    }

    val amountText = remember(item.totalEgp, locale) {
        MoneyFormatter.format(item.totalEgp, locale)
    }
    val pctText = remember(item.percentage, item.totalEgp.minorUnits, locale) {
        formatCategoryPercentage(item.percentage, item.totalEgp.minorUnits, locale)
    }
    val nativeHint = remember(item.nativeCurrencyTotals, locale) {
        val nonEgp = item.nativeCurrencyTotals.entries
            .sortedBy { it.key.ordinal }
            .takeIf { it.size > 1 || it.any { entry -> entry.key != Currency.EGP } }
        nonEgp?.joinToString(" · ") { (_, money) ->
            ltrIsolate(MoneyFormatter.format(money, locale))
        }
    }
    val barColor = if (isExpense) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val rowCd = stringResource(
        R.string.reports_category_row_cd,
        label,
        amountText,
        pctText
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = rowCd }
            .testTag("reports_category_row_${item.categoryId ?: "uncategorized"}"),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = AppSpacing.Small)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ltrIsolate(pctText),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = ltrIsolate(amountText),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (item.totalEgp.minorUnits > 0L) {
                Box(
                    modifier = Modifier
                        .widthIn(min = 2.dp)
                        .fillMaxWidth(item.fraction.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(barColor)
                )
            }
        }

        if (nativeHint != null) {
            Text(
                text = nativeHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatCategoryPercentage(
    percentage: BigDecimal,
    minorUnits: Long,
    locale: Locale
): String {
    if (minorUnits > 0L && percentage < TinyPercentageThreshold) {
        val threshold = formatDecimalNumber(
            TinyPercentageThreshold,
            locale,
            minFractionDigits = 1,
            stripTrailingZeros = false
        )
        return "<$threshold%"
    }
    val pctNumber = formatDecimalNumber(
        percentage,
        locale,
        minFractionDigits = 1,
        stripTrailingZeros = false
    )
    return "$pctNumber%"
}
