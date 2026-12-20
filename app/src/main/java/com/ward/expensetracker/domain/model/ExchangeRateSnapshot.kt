package com.ward.expensetracker.domain.model

import java.math.BigDecimal
import java.time.Instant

private fun validateRate(rate: BigDecimal) {
    require(rate.signum() > 0) { "Exchange rate must be positive" }
    require(rate.stripTrailingZeros().scale() <= 8) {
        "Exchange rate cannot have more than 8 decimal places"
    }
}

/** Reporting rate entered against EGP: one currency unit equals egpPerUnit EGP. */
data class ReportingRateSnapshot(
    val currency: Currency,
    val egpPerUnit: BigDecimal,
    val recordedAt: Instant
) {
    init {
        validateRate(egpPerUnit)
        if (currency == Currency.EGP) {
            require(egpPerUnit.compareTo(BigDecimal.ONE) == 0) {
                "EGP reporting rate must equal 1"
            }
        }
    }
}

/** Actual transfer quote: one fromCurrency unit equals toPerFrom toCurrency units. */
data class TransferRateSnapshot(
    val fromCurrency: Currency,
    val toCurrency: Currency,
    val toPerFrom: BigDecimal,
    val appliedAt: Instant
) {
    init {
        require(fromCurrency != toCurrency) { "Transfer rate currencies must differ" }
        validateRate(toPerFrom)
    }
}
