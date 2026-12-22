package com.ward.expensetracker.feature.accounts.presentation.model

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.Money
import java.math.BigDecimal

sealed interface OpeningBalanceAmountResult {
    data class Success(val amount: Money) : OpeningBalanceAmountResult
    data class Failure(val error: OpeningBalanceAmountError) : OpeningBalanceAmountResult
}

sealed interface OpeningBalanceAmountError {
    data object BlankAmount : OpeningBalanceAmountError
    data object InvalidDecimal : OpeningBalanceAmountError
    data object AmountRoundsToZero : OpeningBalanceAmountError
    data object AmountOverflow : OpeningBalanceAmountError
}

/**
 * Pure Kotlin parser converting signed decimal opening-balance input into [Money]
 * using the selected account's [Currency] and [Money.fromMajorUnits] rounding policy.
 */
object OpeningBalanceFormMapper {
    fun parseAmount(amountText: String?, currency: Currency): OpeningBalanceAmountResult {
        val normalized = amountText?.trim()?.takeIf(String::isNotEmpty)
            ?: return OpeningBalanceAmountResult.Failure(OpeningBalanceAmountError.BlankAmount)

        val decimal = try {
            BigDecimal(normalized)
        } catch (_: NumberFormatException) {
            return OpeningBalanceAmountResult.Failure(OpeningBalanceAmountError.InvalidDecimal)
        }

        val money = try {
            Money.fromMajorUnits(decimal, currency)
        } catch (_: ArithmeticException) {
            return OpeningBalanceAmountResult.Failure(OpeningBalanceAmountError.AmountOverflow)
        }

        if (decimal.signum() != 0 && money.minorUnits == 0L) {
            return OpeningBalanceAmountResult.Failure(OpeningBalanceAmountError.AmountRoundsToZero)
        }

        return OpeningBalanceAmountResult.Success(money)
    }
}
