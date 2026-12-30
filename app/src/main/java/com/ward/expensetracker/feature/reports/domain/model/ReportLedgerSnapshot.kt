package com.ward.expensetracker.feature.reports.domain.model

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.Transaction

/**
 * Consistent point-in-time snapshot of all four ledger tables read atomically within a single
 * SQLite read transaction.
 */
data class ReportLedgerSnapshot(
    val transactions: List<Transaction>,
    val accounts: List<Account>,
    val categories: List<Category>,
    val openingBalances: List<OpeningBalance>
)
