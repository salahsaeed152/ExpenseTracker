package com.ward.expensetracker.feature.reports.domain.repository

import com.ward.expensetracker.feature.reports.domain.model.ReportLedgerSnapshot
import kotlinx.coroutines.flow.Flow

interface ReportSnapshotRepository {
    /**
     * Emits an atomic, point-in-time [ReportLedgerSnapshot] initially and whenever any
     * committed transaction modifies transactions, accounts, categories, or opening balances.
     */
    fun observeSnapshot(): Flow<ReportLedgerSnapshot>
}
