package com.ward.expensetracker.core.presentation

import com.ward.expensetracker.domain.model.Money
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Pure Kotlin formatter rendering exact [Money] minor units with locale-neutral grouping
 * and the currency code suffix, matching existing Home display formatting.
 */
object MoneyFormatter {
    fun format(money: Money, prefix: String = ""): String {
        val decimal = BigDecimal.valueOf(money.minorUnits, money.currency.minorUnitDigits)
        val pattern = if (money.currency.minorUnitDigits > 0) {
            "#,##0.${"0".repeat(money.currency.minorUnitDigits)}"
        } else {
            "#,##0"
        }
        val formatter = DecimalFormat(pattern, DecimalFormatSymbols(Locale.ROOT))
        return "$prefix${formatter.format(decimal)} ${money.currency.code}"
    }
}
