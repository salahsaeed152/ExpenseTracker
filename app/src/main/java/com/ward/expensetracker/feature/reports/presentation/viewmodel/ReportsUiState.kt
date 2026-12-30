package com.ward.expensetracker.feature.reports.presentation.viewmodel

import com.ward.expensetracker.feature.reports.domain.model.FinancialReport
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriod
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriodPreset
import java.time.LocalDate
import java.time.ZoneId

enum class ReportCategoryTab {
    EXPENSE,
    INCOME
}

enum class ReportsObservationError {
    UNEXPECTED,
    INCONSISTENT_TRANSFER_FEE,
    DUPLICATE_ENTRY,
    OVERFLOW
}

enum class BalancesWarningKind {
    DATA_INTEGRITY
}

data class ReportsUiState(
    val period: ReportPeriod = ReportPeriod.resolve(
        preset = ReportPeriodPreset.THIS_MONTH,
        zoneId = ZoneId.systemDefault(),
        today = LocalDate.now()
    ),
    val selectedCategoryTab: ReportCategoryTab = ReportCategoryTab.EXPENSE,
    val report: FinancialReport? = null,
    val isLoading: Boolean = true,
    val isRecalculating: Boolean = false,
    val hasObservedSnapshot: Boolean = false,
    val observationError: ReportsObservationError? = null,
    val isReportStale: Boolean = false,
    val balancesWarning: BalancesWarningKind? = null,
    val showCustomDatePicker: Boolean = false
) {
    val hasReport: Boolean get() = report != null
}
