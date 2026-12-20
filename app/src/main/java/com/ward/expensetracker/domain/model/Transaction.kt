package com.ward.expensetracker.domain.model

import java.time.Instant

/**
 * Posted ledger records are immutable and corrected by void-and-replacement.
 * At the transaction creation boundary, validate referenced account/category existence,
 * archive status, account currency, and category type. For an ExpenseTransaction with
 * transferFeeForId, also validate parent transfer existence, unique fee linkage, and
 * matching source account/currency. Exclude a linked fee whenever its parent is voided.
 */
sealed interface Transaction {
    val id: String
    val occurredAt: Instant
    val createdAt: Instant
    val note: String?
    /** Posted transactions are immutable; corrections use void-and-replacement. */
    val voidedAt: Instant?
}

private fun validateTransactionIdentity(
    id: String,
    accountId: String,
    createdAt: Instant,
    voidedAt: Instant?
) {
    require(id.isNotBlank()) { "Transaction ID must not be blank" }
    require(accountId.isNotBlank()) { "Account ID must not be blank" }
    require(voidedAt == null || !voidedAt.isBefore(createdAt)) {
        "voidedAt must not precede createdAt"
    }
}

data class IncomeTransaction(
    override val id: String,
    override val occurredAt: Instant,
    override val createdAt: Instant,
    override val note: String? = null,
    override val voidedAt: Instant? = null,
    val destinationAccountId: String,
    val amount: Money,
    val categoryId: String? = null,
    val reportingRate: ReportingRateSnapshot
) : Transaction {
    init {
        validateTransactionIdentity(id, destinationAccountId, createdAt, voidedAt)
        require(amount.minorUnits > 0) { "Income amount must be positive" }
        require(categoryId == null || categoryId.isNotBlank()) { "Category ID must not be blank" }
        require(reportingRate.currency == amount.currency) {
            "Reporting rate currency must match income currency"
        }
    }
}

data class ExpenseTransaction(
    override val id: String,
    override val occurredAt: Instant,
    override val createdAt: Instant,
    override val note: String? = null,
    override val voidedAt: Instant? = null,
    val sourceAccountId: String,
    val amount: Money,
    /** Expense categories are required. */
    val categoryId: String,
    val reportingRate: ReportingRateSnapshot,
    /**
     * Non-null for a transfer fee. The referenced transfer's existence, source account,
     * matching currency, uniqueness, and active status must be checked at the creation
     * boundary. A fee for a voided transfer must be excluded with that transfer.
     */
    val transferFeeForId: String? = null
) : Transaction {
    init {
        validateTransactionIdentity(id, sourceAccountId, createdAt, voidedAt)
        require(amount.minorUnits > 0) { "Expense amount must be positive" }
        require(categoryId.isNotBlank()) { "Category ID must not be blank" }
        require(transferFeeForId == null || transferFeeForId.isNotBlank()) {
            "Transfer fee reference must not be blank"
        }
        require(reportingRate.currency == amount.currency) {
            "Reporting rate currency must match expense currency"
        }
    }
}

data class TransferTransaction(
    override val id: String,
    override val occurredAt: Instant,
    override val createdAt: Instant,
    override val note: String? = null,
    override val voidedAt: Instant? = null,
    val sourceAccountId: String,
    val destinationAccountId: String,
    val sentAmount: Money,
    val receivedAmount: Money,
    val appliedRate: TransferRateSnapshot? = null
) : Transaction {
    init {
        require(id.isNotBlank()) { "Transaction ID must not be blank" }
        require(sourceAccountId.isNotBlank()) { "Source account ID must not be blank" }
        require(destinationAccountId.isNotBlank()) { "Destination account ID must not be blank" }
        require(voidedAt == null || !voidedAt.isBefore(createdAt)) {
            "voidedAt must not precede createdAt"
        }
        require(sourceAccountId != destinationAccountId) {
            "A transfer cannot use the same source and destination account"
        }
        require(sentAmount.minorUnits > 0) { "Sent amount must be positive" }
        require(receivedAmount.minorUnits > 0) { "Received amount must be positive" }

        if (sentAmount.currency == receivedAmount.currency) {
            require(sentAmount == receivedAmount) {
                "Same-currency transfers must send and receive equal amounts"
            }
            require(appliedRate == null) {
                "Same-currency transfers must not have an exchange rate"
            }
        } else {
            val rate = requireNotNull(appliedRate) {
                "Cross-currency transfers require an applied rate snapshot"
            }
            require(rate.fromCurrency == sentAmount.currency &&
                rate.toCurrency == receivedAmount.currency) {
                "Transfer rate direction must match sent and received currencies"
            }
            // The sent and received amounts are entered/preserved as actuals independently.
            // The snapshot records the applied quote; it does not recalculate or overwrite either amount.
        }

    }
}
