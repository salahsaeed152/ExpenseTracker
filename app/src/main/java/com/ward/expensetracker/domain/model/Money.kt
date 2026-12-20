package com.ward.expensetracker.domain.model

import java.math.BigDecimal
import java.math.RoundingMode

/** Amount in the currency's smallest unit (for example, piastres, halalas, or cents). */
data class Money(
    val minorUnits: Long,
    val currency: Currency
) {
    companion object {
        /** Converts major units to minor units using HALF_UP; throws on Long overflow. */
        fun fromMajorUnits(value: BigDecimal, currency: Currency): Money {
            val minorUnits = value
                .movePointRight(currency.minorUnitDigits)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
            return Money(minorUnits, currency)
        }
    }
}
