package com.ward.expensetracker.feature.reports.domain.usecase

import com.ward.expensetracker.feature.reports.domain.model.FinancialReport
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriod
import com.ward.expensetracker.feature.reports.domain.repository.ReportSnapshotRepository
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Reactively computes a [FinancialReport] in a single validated ledger pass from an atomic
 * four-table [ReportSnapshotRepository] snapshot.
 *
 * Calculation executes off the main thread on [computationDispatcher] (default [Dispatchers.Default]).
 */
class ObserveFinancialReportUseCase @Inject constructor(
    private val reportSnapshotRepository: ReportSnapshotRepository,
    private val calculateFinancialReportUseCase: CalculateFinancialReportUseCase
) {
    operator fun invoke(
        period: ReportPeriod,
        computationDispatcher: CoroutineDispatcher = Dispatchers.Default
    ): Flow<FinancialReport> = reportSnapshotRepository.observeSnapshot()
        .map { snapshot ->
            calculateFinancialReportUseCase(
                transactions = snapshot.transactions,
                period = period,
                accounts = snapshot.accounts,
                categories = snapshot.categories,
                openingBalances = snapshot.openingBalances,
                categoriesObserved = true,
                includeBalances = true
            )
        }
        .flowOn(computationDispatcher)
        .distinctUntilChanged()
}
