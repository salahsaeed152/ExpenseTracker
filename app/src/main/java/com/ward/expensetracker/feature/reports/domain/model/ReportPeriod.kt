package com.ward.expensetracker.feature.reports.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

enum class ReportPeriodPreset {
    THIS_MONTH,
    LAST_MONTH,
    LAST_3_MONTHS,
    THIS_YEAR,
    CUSTOM
}

enum class TrendGranularity {
    DAILY,
    MONTHLY
}

/**
 * Inclusive calendar date range `[startDate, endDate]` resolved into half-open UTC instants
 * `[startInclusive, endExclusive)` in the given [zoneId].
 */
data class ReportPeriod(
    val preset: ReportPeriodPreset,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val zoneId: ZoneId
) {
    init {
        require(!endDate.isBefore(startDate)) {
            "ReportPeriod endDate ($endDate) must not precede startDate ($startDate)"
        }
    }

    val startInclusive: Instant = startDate.atStartOfDay(zoneId).toInstant()
    val endExclusive: Instant = endDate.plusDays(1).atStartOfDay(zoneId).toInstant()

    val inclusiveDayCount: Long = ChronoUnit.DAYS.between(startDate, endDate) + 1L

    val trendGranularity: TrendGranularity =
        if (inclusiveDayCount <= MAX_DAILY_BUCKET_DAYS) TrendGranularity.DAILY else TrendGranularity.MONTHLY

    val canStep: Boolean = preset != ReportPeriodPreset.CUSTOM

    fun stepPrevious(): ReportPeriod = step(direction = -1L)

    fun stepNext(): ReportPeriod = step(direction = 1L)

    private fun step(direction: Long): ReportPeriod = when (preset) {
        ReportPeriodPreset.THIS_MONTH,
        ReportPeriodPreset.LAST_MONTH -> {
            val targetMonth = YearMonth.from(startDate).plusMonths(direction)
            copy(
                startDate = targetMonth.atDay(1),
                endDate = targetMonth.atEndOfMonth()
            )
        }

        ReportPeriodPreset.LAST_3_MONTHS -> {
            val startMonth = YearMonth.from(startDate).plusMonths(direction * 3L)
            val endMonth = startMonth.plusMonths(2L)
            copy(
                startDate = startMonth.atDay(1),
                endDate = endMonth.atEndOfMonth()
            )
        }

        ReportPeriodPreset.THIS_YEAR -> {
            val targetYear = startDate.year + direction.toInt()
            copy(
                startDate = LocalDate.of(targetYear, 1, 1),
                endDate = LocalDate.of(targetYear, 12, 31)
            )
        }

        ReportPeriodPreset.CUSTOM -> this
    }

    companion object {
        const val MAX_DAILY_BUCKET_DAYS: Long = 31L

        fun resolve(
            preset: ReportPeriodPreset,
            zoneId: ZoneId = ZoneId.systemDefault(),
            today: LocalDate = LocalDate.now(zoneId)
        ): ReportPeriod = when (preset) {
            ReportPeriodPreset.THIS_MONTH -> {
                val month = YearMonth.from(today)
                ReportPeriod(
                    preset = preset,
                    startDate = month.atDay(1),
                    endDate = month.atEndOfMonth(),
                    zoneId = zoneId
                )
            }

            ReportPeriodPreset.LAST_MONTH -> {
                val month = YearMonth.from(today).minusMonths(1)
                ReportPeriod(
                    preset = preset,
                    startDate = month.atDay(1),
                    endDate = month.atEndOfMonth(),
                    zoneId = zoneId
                )
            }

            ReportPeriodPreset.LAST_3_MONTHS -> {
                val endMonth = YearMonth.from(today)
                val startMonth = endMonth.minusMonths(2)
                ReportPeriod(
                    preset = preset,
                    startDate = startMonth.atDay(1),
                    endDate = endMonth.atEndOfMonth(),
                    zoneId = zoneId
                )
            }

            ReportPeriodPreset.THIS_YEAR -> ReportPeriod(
                preset = preset,
                startDate = LocalDate.of(today.year, 1, 1),
                endDate = LocalDate.of(today.year, 12, 31),
                zoneId = zoneId
            )

            ReportPeriodPreset.CUSTOM -> {
                val month = YearMonth.from(today)
                ReportPeriod(
                    preset = ReportPeriodPreset.CUSTOM,
                    startDate = month.atDay(1),
                    endDate = today,
                    zoneId = zoneId
                )
            }
        }

        fun custom(
            startDate: LocalDate,
            endDate: LocalDate,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): ReportPeriod = ReportPeriod(
            preset = ReportPeriodPreset.CUSTOM,
            startDate = startDate,
            endDate = endDate,
            zoneId = zoneId
        )

        /**
         * Converts Material 3 DateRangePicker UTC-midnight epoch milliseconds into a [ReportPeriod]
         * interpreted in [zoneId], avoiding off-by-one-day shifts in non-UTC time zones.
         */
        fun fromUtcPickerMillis(
            startMillis: Long,
            endMillis: Long,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): ReportPeriod {
            val startDate = Instant.ofEpochMilli(startMillis).atZone(ZoneOffset.UTC).toLocalDate()
            val endDate = Instant.ofEpochMilli(endMillis).atZone(ZoneOffset.UTC).toLocalDate()
            val (normalizedStart, normalizedEnd) = if (startDate.isAfter(endDate)) {
                endDate to startDate
            } else {
                startDate to endDate
            }
            return custom(
                startDate = normalizedStart,
                endDate = normalizedEnd,
                zoneId = zoneId
            )
        }
    }
}
