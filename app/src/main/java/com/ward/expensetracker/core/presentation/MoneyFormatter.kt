package com.ward.expensetracker.core.presentation

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.Money
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.util.Locale

/**
 * Pure Kotlin formatter rendering exact [Money] minor units with locale-aware grouping/numerals
 * and the Latin ISO currency code suffix.
 */
object MoneyFormatter {
    fun format(money: Money, prefix: String = ""): String =
        format(money = money, locale = Locale.ROOT, prefix = prefix)

    fun format(money: Money, locale: Locale, prefix: String = ""): String =
        format(
            minorUnits = money.minorUnits,
            currency = money.currency,
            locale = locale,
            prefix = prefix
        )

    fun format(
        minorUnits: Long,
        currency: Currency,
        locale: Locale,
        prefix: String = ""
    ): String {
        val decimal = BigDecimal.valueOf(minorUnits, currency.minorUnitDigits)
        val pattern = if (currency.minorUnitDigits > 0) {
            "#,##0.${"0".repeat(currency.minorUnitDigits)}"
        } else {
            "#,##0"
        }
        val formatter = DecimalFormat(pattern, decimalFormatSymbolsForLocale(locale)).apply {
            roundingMode = RoundingMode.HALF_UP
        }
        return "$prefix${formatter.format(decimal)} ${currency.code}"
    }
}
