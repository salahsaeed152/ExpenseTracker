package com.ward.expensetracker.domain.usecase

import com.ward.expensetracker.domain.model.DuplicateLedgerEntryException
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction

/**
 * Single source of truth for ledger consistency checks and voided-parent-transfer lookup
 * shared across balance and financial summary calculators.
 */
internal object LedgerCalculationSupport {
    /**
     * Validates unique transaction IDs and linked transfer-fee integrity across the full ledger,
     * returning the set of voided transfer IDs (including transfers outside any requested period).
     */
    fun validateLedgerAndFindVoidedTransferIds(transactions: List<Transaction>): Set<String> {
        val transactionsById = HashMap<String, Transaction>(transactions.size)
        val voidedTransferIds = HashSet<String>()

        for (transaction in transactions) {
            if (transactionsById.put(transaction.id, transaction) != null) {
                throw DuplicateLedgerEntryException("Duplicate transaction ID in ledger: '${transaction.id}'")
            }
            if (transaction is TransferTransaction && transaction.voidedAt != null) {
                voidedTransferIds.add(transaction.id)
            }
        }

        val seenFeeParentIds = HashSet<String>()
        for (transaction in transactions) {
            if (transaction is ExpenseTransaction) {
                val parentTransferId = transaction.transferFeeForId ?: continue
                val parent = transactionsById[parentTransferId]
                    ?: throw InconsistentTransferFeeException(
                        "Transfer fee '${transaction.id}' references missing transfer '$parentTransferId'"
                    )
                val parentTransfer = parent as? TransferTransaction
                    ?: throw InconsistentTransferFeeException(
                        "Transfer fee '${transaction.id}' references non-transfer transaction '$parentTransferId'"
                    )
                if (transaction.sourceAccountId != parentTransfer.sourceAccountId) {
                    throw InconsistentTransferFeeException(
                        "Transfer fee '${transaction.id}' source account '${transaction.sourceAccountId}' " +
                            "does not match parent transfer '$parentTransferId' source account '${parentTransfer.sourceAccountId}'"
                    )
                }
                if (transaction.amount.currency != parentTransfer.sentAmount.currency) {
                    throw InconsistentTransferFeeException(
                        "Transfer fee '${transaction.id}' currency '${transaction.amount.currency.code}' " +
                            "does not match parent transfer '$parentTransferId' sent currency '${parentTransfer.sentAmount.currency.code}'"
                    )
                }
                if (!seenFeeParentIds.add(parentTransferId)) {
                    throw InconsistentTransferFeeException(
                        "Multiple transfer fees reference transfer '$parentTransferId' (duplicate fee '${transaction.id}')"
                    )
                }
            }
        }

        return voidedTransferIds
    }

    fun isExcludedFromCalculations(
        transaction: Transaction,
        voidedTransferIds: Set<String>
    ): Boolean = transaction.voidedAt != null ||
        (transaction is ExpenseTransaction && transaction.transferFeeForId in voidedTransferIds)
}
