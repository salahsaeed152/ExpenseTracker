package com.ward.expensetracker.feature.reports.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.core.presentation.dateTimeDecimalStyleForLocale
import com.ward.expensetracker.core.presentation.formatWholeNumber
import com.ward.expensetracker.core.presentation.localizedDateFormatter
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.core.presentation.resolveEffectiveDisplayLocale
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriod
import com.ward.expensetracker.feature.reports.domain.model.TrendBucket
import com.ward.expensetracker.feature.reports.domain.model.TrendGranularity
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSpacing
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private const val LAZY_ROW_BUCKET_THRESHOLD = 31

private data class TrendBucketDisplayModel(
    val key: String,
    val axisLabel: String,
    val accessibleLabel: String,
    val incomeText: String,
    val expenseText: String,
    val incomeMinorUnits: Long,
    val expenseMinorUnits: Long
)

@Composable
internal fun ReportTrendChartCard(
    period: ReportPeriod,
    trends: List<TrendBucket>,
    hasRoundingDiff: Boolean,
    locale: Locale,
    modifier: Modifier = Modifier
) {
    val incomeColor = MaterialTheme.colorScheme.primary
    val expenseColor = MaterialTheme.colorScheme.error
    val baselineColor = MaterialTheme.colorScheme.outlineVariant
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val maxMinorUnits = remember(trends) {
        trends.maxOfOrNull { maxOf(it.incomeEgp.minorUnits, it.expenseEgp.minorUnits) }
            ?.coerceAtLeast(1L) ?: 1L
    }
    val hasAnyActivity = remember(trends) {
        trends.any { it.transactionCount > 0 }
    }

    val spansMultipleMonths = remember(trends) {
        trends.map { YearMonth.from(it.bucketDate) }.distinct().size > 1
    }
    val spansMultipleYears = remember(trends) {
        trends.map { it.bucketDate.year }.distinct().size > 1
    }

    val displayModels = remember(
        trends,
        period.trendGranularity,
        period.zoneId,
        locale,
        spansMultipleMonths,
        spansMultipleYears
    ) {
        val effectiveLocale = resolveEffectiveDisplayLocale(locale)
        val decimalStyle = dateTimeDecimalStyleForLocale(locale)
        val fullDailyFormatter = localizedDateFormatter(
            locale = locale,
            zoneId = period.zoneId,
            style = FormatStyle.MEDIUM
        )
        val crossMonthDailyFormatter = DateTimeFormatter.ofPattern("d MMM", effectiveLocale)
            .withDecimalStyle(decimalStyle)
            .withZone(period.zoneId)
        val monthOnlyFormatter = DateTimeFormatter.ofPattern("MMM", effectiveLocale)
            .withDecimalStyle(decimalStyle)
            .withZone(period.zoneId)
        val monthYearAxisFormatter = DateTimeFormatter.ofPattern("MMM yy", effectiveLocale)
            .withDecimalStyle(decimalStyle)
            .withZone(period.zoneId)
        val fullMonthFormatter = DateTimeFormatter.ofPattern("LLLL yyyy", effectiveLocale)
            .withDecimalStyle(decimalStyle)
            .withZone(period.zoneId)

        trends.map { bucket ->
            val axisLabel = when (period.trendGranularity) {
                TrendGranularity.DAILY -> if (spansMultipleMonths) {
                    crossMonthDailyFormatter.format(bucket.bucketDate)
                } else {
                    formatWholeNumber(bucket.bucketDate.dayOfMonth, locale, useGrouping = false)
                }

                TrendGranularity.MONTHLY -> if (spansMultipleYears) {
                    monthYearAxisFormatter.format(bucket.bucketDate)
                } else {
                    monthOnlyFormatter.format(bucket.bucketDate)
                }
            }
            val accessibleLabel = when (period.trendGranularity) {
                TrendGranularity.DAILY -> fullDailyFormatter.format(bucket.bucketDate)
                TrendGranularity.MONTHLY -> fullMonthFormatter.format(bucket.bucketDate)
            }
            TrendBucketDisplayModel(
                key = bucket.bucketDate.toString(),
                axisLabel = axisLabel,
                accessibleLabel = accessibleLabel,
                incomeText = MoneyFormatter.format(bucket.incomeEgp, locale),
                expenseText = MoneyFormatter.format(bucket.expenseEgp, locale),
                incomeMinorUnits = bucket.incomeEgp.minorUnits,
                expenseMinorUnits = bucket.expenseEgp.minorUnits
            )
        }
    }

    val chartSummaryCd = stringResource(
        R.string.reports_trends_chart_cd,
        trends.size,
        stringResource(
            if (period.trendGranularity == TrendGranularity.DAILY) R.string.reports_trends_daily
            else R.string.reports_trends_monthly
        )
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("reports_trends_card"),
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.reports_trends_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = AppShapes.Control,
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = stringResource(
                            if (period.trendGranularity == TrendGranularity.DAILY) {
                                R.string.reports_trends_daily
                            } else {
                                R.string.reports_trends_monthly
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(horizontal = AppSpacing.Small, vertical = AppSpacing.Compact)
                            .testTag("reports_trends_granularity")
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Standard),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendChip(
                    color = incomeColor,
                    label = stringResource(R.string.reports_summary_income_label)
                )
                LegendChip(
                    color = expenseColor,
                    label = stringResource(R.string.reports_summary_expense_label)
                )
            }

            if (!hasAnyActivity) {
                Text(
                    text = stringResource(R.string.reports_trends_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val bucketWidth = when {
                    period.trendGranularity == TrendGranularity.DAILY && spansMultipleMonths -> 48.dp
                    period.trendGranularity == TrendGranularity.MONTHLY && spansMultipleYears -> 48.dp
                    trends.size <= 7 -> 44.dp
                    else -> 36.dp
                }

                if (displayModels.size > LAZY_ROW_BUCKET_THRESHOLD) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = chartSummaryCd }
                            .testTag("reports_trends_chart"),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small)
                    ) {
                        items(displayModels, key = { it.key }) { bucket ->
                            TrendBucketColumn(
                                bucket = bucket,
                                bucketWidth = bucketWidth,
                                maxMinorUnits = maxMinorUnits,
                                incomeColor = incomeColor,
                                expenseColor = expenseColor,
                                baselineColor = baselineColor,
                                isRtl = isRtl
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .semantics { contentDescription = chartSummaryCd }
                            .testTag("reports_trends_chart"),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small)
                    ) {
                        displayModels.forEach { bucket ->
                            TrendBucketColumn(
                                bucket = bucket,
                                bucketWidth = bucketWidth,
                                maxMinorUnits = maxMinorUnits,
                                incomeColor = incomeColor,
                                expenseColor = expenseColor,
                                baselineColor = baselineColor,
                                isRtl = isRtl
                            )
                        }
                    }
                }

                val peakIncome = displayModels
                    .filter { it.incomeMinorUnits > 0L }
                    .maxByOrNull { it.incomeMinorUnits }
                val peakExpense = displayModels
                    .filter { it.expenseMinorUnits > 0L }
                    .maxByOrNull { it.expenseMinorUnits }

                val peakParts = buildList {
                    if (peakIncome != null) {
                        add(
                            stringResource(
                                R.string.reports_trends_peak_income_with_date,
                                ltrIsolate(peakIncome.incomeText),
                                peakIncome.accessibleLabel
                            )
                        )
                    }
                    if (peakExpense != null) {
                        add(
                            stringResource(
                                R.string.reports_trends_peak_expense_with_date,
                                ltrIsolate(peakExpense.expenseText),
                                peakExpense.accessibleLabel
                            )
                        )
                    }
                }
                if (peakParts.isNotEmpty()) {
                    Text(
                        text = peakParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("reports_trends_peak_summary")
                    )
                }

                if (hasRoundingDiff) {
                    Text(
                        text = stringResource(R.string.reports_rounding_diff_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun TrendBucketColumn(
    bucket: TrendBucketDisplayModel,
    bucketWidth: Dp,
    maxMinorUnits: Long,
    incomeColor: Color,
    expenseColor: Color,
    baselineColor: Color,
    isRtl: Boolean
) {
    val bucketCd = stringResource(
        R.string.reports_trends_bucket_cd,
        bucket.accessibleLabel,
        bucket.incomeText,
        bucket.expenseText
    )

    Column(
        modifier = Modifier
            .width(bucketWidth)
            .clearAndSetSemantics { contentDescription = bucketCd },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
    ) {
        Canvas(
            modifier = Modifier
                .width(bucketWidth)
                .height(120.dp)
        ) {
            val strokePx = 1.dp.toPx()
            val barGapPx = 2.dp.toPx()
            val topPaddingPx = 4.dp.toPx()
            val minBarWidthPx = 3.dp.toPx()
            val minBarHeightPx = 2.dp.toPx()
            val cornerPx = 2.dp.toPx()

            val baselineY = size.height - strokePx / 2f
            drawLine(
                color = baselineColor,
                start = Offset(0f, baselineY),
                end = Offset(size.width, baselineY),
                strokeWidth = strokePx
            )

            val barWidth = ((size.width - barGapPx * 3f) / 2f).coerceAtLeast(minBarWidthPx)
            val usableHeight = (baselineY - topPaddingPx).coerceAtLeast(minBarHeightPx)
            val incomeHeight = if (bucket.incomeMinorUnits > 0L) {
                ((bucket.incomeMinorUnits.toFloat() / maxMinorUnits.toFloat()) * usableHeight)
                    .coerceAtLeast(minBarHeightPx)
            } else {
                0f
            }
            val expenseHeight = if (bucket.expenseMinorUnits > 0L) {
                ((bucket.expenseMinorUnits.toFloat() / maxMinorUnits.toFloat()) * usableHeight)
                    .coerceAtLeast(minBarHeightPx)
            } else {
                0f
            }

            val startBarX = barGapPx
            val endBarX = barGapPx * 2f + barWidth
            val incomeX = if (isRtl) endBarX else startBarX
            val expenseX = if (isRtl) startBarX else endBarX
            val corner = CornerRadius(cornerPx, cornerPx)

            if (incomeHeight > 0f) {
                drawRoundRect(
                    color = incomeColor,
                    topLeft = Offset(incomeX, baselineY - incomeHeight),
                    size = Size(barWidth, incomeHeight),
                    cornerRadius = corner
                )
            }
            if (expenseHeight > 0f) {
                drawRoundRect(
                    color = expenseColor,
                    topLeft = Offset(expenseX, baselineY - expenseHeight),
                    size = Size(barWidth, expenseHeight),
                    cornerRadius = corner
                )
            }
        }
        Text(
            text = bucket.axisLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LegendChip(
    color: Color,
    label: String
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Compact),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
