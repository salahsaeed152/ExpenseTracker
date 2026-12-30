package com.ward.expensetracker.feature.reports.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.dateTimeDecimalStyleForLocale
import com.ward.expensetracker.core.presentation.formatWholeNumber
import com.ward.expensetracker.core.presentation.localizedDateFormatter
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.core.presentation.resolveEffectiveDisplayLocale
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriod
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriodPreset
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSize
import com.ward.expensetracker.ui.theme.AppSpacing
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun ReportPeriodSelector(
    period: ReportPeriod,
    locale: Locale,
    onSelectPreset: (ReportPeriodPreset) -> Unit,
    onStepPrevious: () -> Unit,
    onStepNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val prevIcon = remember { autoMirroredChevronStart() }
    val nextIcon = remember { autoMirroredChevronEnd() }
    val rangeFormatter = remember(locale, period.zoneId) {
        localizedDateFormatter(
            locale = locale,
            zoneId = period.zoneId,
            style = FormatStyle.MEDIUM
        )
    }
    val monthFormatter = remember(locale, period.zoneId) {
        DateTimeFormatter.ofPattern("LLLL yyyy", resolveEffectiveDisplayLocale(locale))
            .withDecimalStyle(dateTimeDecimalStyleForLocale(locale))
            .withZone(period.zoneId)
    }
    val periodLabel = remember(period, rangeFormatter, monthFormatter, locale) {
        formatPeriodLabel(period, rangeFormatter, monthFormatter, locale)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small)
        ) {
            ReportPeriodPreset.entries.forEach { preset ->
                FilterChip(
                    selected = period.preset == preset,
                    onClick = { onSelectPreset(preset) },
                    label = {
                        Text(
                            text = stringResource(preset.labelRes()),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                        .testTag("reports_preset_${preset.name.lowercase()}")
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.Control,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppSpacing.Compact, vertical = AppSpacing.Compact),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val prevCd = stringResource(R.string.reports_period_previous_cd)
                val nextCd = stringResource(R.string.reports_period_next_cd)
                IconButton(
                    onClick = onStepPrevious,
                    enabled = period.canStep,
                    modifier = Modifier.testTag("reports_period_previous")
                ) {
                    Icon(
                        imageVector = prevIcon,
                        contentDescription = prevCd,
                        modifier = Modifier.size(AppSize.IconStandard),
                        tint = if (period.canStep) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    )
                }

                Text(
                    text = periodLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = AppSpacing.Small)
                        .semantics { contentDescription = periodLabel }
                        .testTag("reports_period_label")
                )

                IconButton(
                    onClick = onStepNext,
                    enabled = period.canStep,
                    modifier = Modifier.testTag("reports_period_next")
                ) {
                    Icon(
                        imageVector = nextIcon,
                        contentDescription = nextCd,
                        modifier = Modifier.size(AppSize.IconStandard),
                        tint = if (period.canStep) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportDateRangePickerDialog(
    initialPeriod: ReportPeriod,
    onConfirm: (Long, Long) -> Unit,
    onDismiss: () -> Unit
) {
    val initialStartMillis = remember(initialPeriod.startDate) {
        initialPeriod.startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val initialEndMillis = remember(initialPeriod.endDate) {
        initialPeriod.endDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStartMillis,
        initialSelectedEndDateMillis = initialEndMillis
    )
    val canConfirm = pickerState.selectedStartDateMillis != null &&
        pickerState.selectedEndDateMillis != null

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val start = pickerState.selectedStartDateMillis
                    val end = pickerState.selectedEndDateMillis
                    if (start != null && end != null) {
                        onConfirm(start, end)
                    }
                },
                enabled = canConfirm,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("reports_date_range_confirm")
            ) {
                Text(stringResource(R.string.reports_date_range_apply))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("reports_date_range_cancel")
            ) {
                Text(stringResource(R.string.accounts_action_cancel))
            }
        }
    ) {
        DateRangePicker(
            state = pickerState,
            modifier = Modifier
                .weight(1f)
                .padding(top = AppSpacing.Small),
            title = {
                Text(
                    text = stringResource(R.string.reports_date_range_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = AppSpacing.Standard, vertical = AppSpacing.Small)
                )
            },
            showModeToggle = true
        )
    }
}

private fun formatPeriodLabel(
    period: ReportPeriod,
    rangeFormatter: DateTimeFormatter,
    monthFormatter: DateTimeFormatter,
    locale: Locale
): String = when (period.preset) {
    ReportPeriodPreset.THIS_MONTH,
    ReportPeriodPreset.LAST_MONTH -> monthFormatter.format(period.startDate)

    ReportPeriodPreset.THIS_YEAR -> formatWholeNumber(
        value = period.startDate.year,
        locale = locale,
        useGrouping = false
    )

    ReportPeriodPreset.LAST_3_MONTHS,
    ReportPeriodPreset.CUSTOM -> {
        val start = rangeFormatter.format(period.startDate)
        val end = rangeFormatter.format(period.endDate)
        if (period.startDate == period.endDate) start else "${ltrIsolate(start)} – ${ltrIsolate(end)}"
    }
}

private fun ReportPeriodPreset.labelRes(): Int = when (this) {
    ReportPeriodPreset.THIS_MONTH -> R.string.reports_preset_this_month
    ReportPeriodPreset.LAST_MONTH -> R.string.reports_preset_last_month
    ReportPeriodPreset.LAST_3_MONTHS -> R.string.reports_preset_last_3_months
    ReportPeriodPreset.THIS_YEAR -> R.string.reports_preset_this_year
    ReportPeriodPreset.CUSTOM -> R.string.reports_preset_custom
}

private fun autoMirroredChevronStart(): ImageVector = ImageVector.Builder(
    name = "ReportsChevronStart",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
    autoMirror = true
).apply {
    path(fill = SolidColor(androidx.compose.ui.graphics.Color.Black)) {
        moveTo(15.41f, 7.41f)
        lineTo(14f, 6f)
        lineToRelative(-6f, 6f)
        lineToRelative(6f, 6f)
        lineToRelative(1.41f, -1.41f)
        lineTo(10.83f, 12f)
        close()
    }
}.build()

private fun autoMirroredChevronEnd(): ImageVector = ImageVector.Builder(
    name = "ReportsChevronEnd",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
    autoMirror = true
).apply {
    path(fill = SolidColor(androidx.compose.ui.graphics.Color.Black)) {
        moveTo(10f, 6f)
        lineTo(8.59f, 7.41f)
        lineTo(13.17f, 12f)
        lineToRelative(-4.58f, 4.59f)
        lineTo(10f, 18f)
        lineToRelative(6f, -6f)
        close()
    }
}.build()
