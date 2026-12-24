package com.ward.expensetracker.core.presentation

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ward.expensetracker.R
import com.ward.expensetracker.domain.model.Currency
import java.util.Locale

@StringRes
fun Currency.nameRes(): Int = when (this) {
    Currency.EGP -> R.string.currency_egp_name
    Currency.SAR -> R.string.currency_sar_name
    Currency.USD -> R.string.currency_usd_name
}

@StringRes
fun currencyNameResOrNull(currencyCode: String): Int? =
    when (currencyCode.trim().uppercase(Locale.ROOT)) {
        Currency.EGP.code -> R.string.currency_egp_name
        Currency.SAR.code -> R.string.currency_sar_name
        Currency.USD.code -> R.string.currency_usd_name
        else -> null
    }

fun resolveCurrencyName(context: Context, currencyCode: String): String =
    currencyNameResOrNull(currencyCode)?.let(context::getString) ?: currencyCode

fun formatCurrencyNameWithCode(context: Context, currency: Currency): String =
    context.getString(
        R.string.currency_name_with_code,
        context.getString(currency.nameRes()),
        currency.code
    )

fun formatCurrencyNameWithCode(context: Context, currencyCode: String): String {
    val nameRes = currencyNameResOrNull(currencyCode) ?: return currencyCode
    return context.getString(
        R.string.currency_name_with_code,
        context.getString(nameRes),
        currencyCode
    )
}

@Composable
fun Currency.localizedName(): String = stringResource(nameRes())

@Composable
fun Currency.localizedNameWithCode(): String = stringResource(
    R.string.currency_name_with_code,
    localizedName(),
    code
)
