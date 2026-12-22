package com.ward.expensetracker.domain.usecase

import com.ward.expensetracker.domain.model.FinancialSummary
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Reactively computes Income and Expense summaries for a half-open
 * `[periodStartInclusive, periodEndExclusive)` interval whenever the full transaction ledger
 * changes.
 *
 * Uses `transactionRepository.observeAll()` so full-ledger validation and voided parent transfers
 * outside the requested period continue to apply. Historical reporting rates are embedded on each
 * transaction, so no separate rate repository is required. All calculation and validation logic is
 * delegated to [CalculateFinancialSummaryUseCase]; upstream and validation exceptions propagate
 * unchanged to callers.
 */
class ObserveFinancialSummaryUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val calculateFinancialSummaryUseCase: CalculateFinancialSummaryUseCase
) {
    operator fun invoke(
        periodStartInclusive: Instant,
        periodEndExclusive: Instant
    ): Flow<FinancialSummary> {
        require(periodStartInclusive.isBefore(periodEndExclusive)) {
            "periodStartInclusive ($periodStartInclusive) must precede periodEndExclusive ($periodEndExclusive)"
        }
        return transactionRepository.observeAll()
            .map { transactions ->
                calculateFinancialSummaryUseCase(
                    transactions = transactions,
                    periodStartInclusive = periodStartInclusive,
                    periodEndExclusive = periodEndExclusive
                )
            }
            .distinctUntilChanged()
    }
}
