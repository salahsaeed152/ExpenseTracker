package com.ward.expensetracker.feature.reports.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportPeriodTest {

    private val cairo = ZoneId.of("Africa/Cairo")
    private val utc = ZoneOffset.UTC

    @Test
    fun resolveThisMonth_handlesLeapYearFebruary() {
        val period = ReportPeriod.resolve(
            preset = ReportPeriodPreset.THIS_MONTH,
            zoneId = utc,
            today = LocalDate.of(2024, 2, 15)
        )
        assertEquals(LocalDate.of(2024, 2, 1), period.startDate)
        assertEquals(LocalDate.of(2024, 2, 29), period.endDate)
        assertEquals(29L, period.inclusiveDayCount)
        assertEquals(TrendGranularity.DAILY, period.trendGranularity)
        assertTrue(period.canStep)
        assertEquals(Instant.parse("2024-02-01T00:00:00Z"), period.startInclusive)
        assertEquals(Instant.parse("2024-03-01T00:00:00Z"), period.endExclusive)
    }

    @Test
    fun resolveLastMonth_rollsOverYearBoundaryFromJanuary() {
        val period = ReportPeriod.resolve(
            preset = ReportPeriodPreset.LAST_MONTH,
            zoneId = utc,
            today = LocalDate.of(2026, 1, 10)
        )
        assertEquals(LocalDate.of(2025, 12, 1), period.startDate)
        assertEquals(LocalDate.of(2025, 12, 31), period.endDate)
        assertEquals(31L, period.inclusiveDayCount)
        assertEquals(TrendGranularity.DAILY, period.trendGranularity)
    }

    @Test
    fun resolveLast3Months_spansFullThreeCalendarMonthsAndUsesMonthlyBuckets() {
        val period = ReportPeriod.resolve(
            preset = ReportPeriodPreset.LAST_3_MONTHS,
            zoneId = utc,
            today = LocalDate.of(2026, 1, 20)
        )
        assertEquals(LocalDate.of(2025, 11, 1), period.startDate)
        assertEquals(LocalDate.of(2026, 1, 31), period.endDate)
        assertEquals(92L, period.inclusiveDayCount)
        assertEquals(TrendGranularity.MONTHLY, period.trendGranularity)
        assertTrue(period.canStep)
    }

    @Test
    fun resolveThisYear_spansJanToDecAndUsesMonthlyBuckets() {
        val period = ReportPeriod.resolve(
            preset = ReportPeriodPreset.THIS_YEAR,
            zoneId = utc,
            today = LocalDate.of(2026, 7, 4)
        )
        assertEquals(LocalDate.of(2026, 1, 1), period.startDate)
        assertEquals(LocalDate.of(2026, 12, 31), period.endDate)
        assertEquals(365L, period.inclusiveDayCount)
        assertEquals(TrendGranularity.MONTHLY, period.trendGranularity)
    }

    @Test
    fun steppingMovesMonthsThreeMonthsAndYearsCleanly() {
        val month = ReportPeriod.resolve(
            preset = ReportPeriodPreset.THIS_MONTH,
            zoneId = utc,
            today = LocalDate.of(2026, 1, 15)
        )
        val prevMonth = month.stepPrevious()
        assertEquals(LocalDate.of(2025, 12, 1), prevMonth.startDate)
        assertEquals(LocalDate.of(2025, 12, 31), prevMonth.endDate)
        assertEquals(month, prevMonth.stepNext())

        val quarter = ReportPeriod.resolve(
            preset = ReportPeriodPreset.LAST_3_MONTHS,
            zoneId = utc,
            today = LocalDate.of(2026, 5, 15)
        )
        val prevQuarter = quarter.stepPrevious()
        assertEquals(LocalDate.of(2025, 12, 1), prevQuarter.startDate)
        assertEquals(LocalDate.of(2026, 2, 28), prevQuarter.endDate)
        assertEquals(quarter, prevQuarter.stepNext())

        val year = ReportPeriod.resolve(
            preset = ReportPeriodPreset.THIS_YEAR,
            zoneId = utc,
            today = LocalDate.of(2026, 6, 1)
        )
        val prevYear = year.stepPrevious()
        assertEquals(LocalDate.of(2025, 1, 1), prevYear.startDate)
        assertEquals(LocalDate.of(2025, 12, 31), prevYear.endDate)
        assertEquals(year, prevYear.stepNext())
    }

    @Test
    fun customPeriodCannotStepAndNormalizesGranularityAt31DayBoundary() {
        val exact31 = ReportPeriod.custom(
            startDate = LocalDate.of(2026, 3, 1),
            endDate = LocalDate.of(2026, 3, 31),
            zoneId = utc
        )
        assertEquals(31L, exact31.inclusiveDayCount)
        assertEquals(TrendGranularity.DAILY, exact31.trendGranularity)
        assertFalse(exact31.canStep)
        assertEquals(exact31, exact31.stepPrevious())
        assertEquals(exact31, exact31.stepNext())

        val days32 = ReportPeriod.custom(
            startDate = LocalDate.of(2026, 3, 1),
            endDate = LocalDate.of(2026, 4, 1),
            zoneId = utc
        )
        assertEquals(32L, days32.inclusiveDayCount)
        assertEquals(TrendGranularity.MONTHLY, days32.trendGranularity)
    }

    @Test
    fun fromUtcPickerMillis_decodesUtcDatesInCairoZoneAndNormalizesReversedRange() {
        val startUtcMillis = LocalDate.of(2026, 3, 10).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val endUtcMillis = LocalDate.of(2026, 3, 15).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

        val period = ReportPeriod.fromUtcPickerMillis(
            startMillis = endUtcMillis,
            endMillis = startUtcMillis,
            zoneId = cairo
        )
        assertEquals(ReportPeriodPreset.CUSTOM, period.preset)
        assertEquals(LocalDate.of(2026, 3, 10), period.startDate)
        assertEquals(LocalDate.of(2026, 3, 15), period.endDate)
        assertEquals(cairo, period.zoneId)
        assertEquals(
            LocalDate.of(2026, 3, 10).atStartOfDay(cairo).toInstant(),
            period.startInclusive
        )
        assertEquals(
            LocalDate.of(2026, 3, 16).atStartOfDay(cairo).toInstant(),
            period.endExclusive
        )
    }

    @Test
    fun cairoDstTransitions_useExactLocalStartOfDayInstants() {
        val springForwardDay = ReportPeriod.custom(
            startDate = LocalDate.of(2026, 4, 24),
            endDate = LocalDate.of(2026, 4, 24),
            zoneId = cairo
        )
        assertEquals(
            LocalDate.of(2026, 4, 24).atStartOfDay(cairo).toInstant(),
            springForwardDay.startInclusive
        )
        assertEquals(
            LocalDate.of(2026, 4, 25).atStartOfDay(cairo).toInstant(),
            springForwardDay.endExclusive
        )

        val fallBackDay = ReportPeriod.custom(
            startDate = LocalDate.of(2026, 10, 29),
            endDate = LocalDate.of(2026, 10, 30),
            zoneId = cairo
        )
        assertEquals(
            LocalDate.of(2026, 10, 29).atStartOfDay(cairo).toInstant(),
            fallBackDay.startInclusive
        )
        assertEquals(
            LocalDate.of(2026, 10, 31).atStartOfDay(cairo).toInstant(),
            fallBackDay.endExclusive
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun constructorRejectsEndDateBeforeStartDate() {
        ReportPeriod.custom(
            startDate = LocalDate.of(2026, 5, 10),
            endDate = LocalDate.of(2026, 5, 9),
            zoneId = utc
        )
    }
}
