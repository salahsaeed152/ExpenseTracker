package com.ward.expensetracker.feature.accounts.presentation.model

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningBalanceFormMapperTest {
    @Test
    fun parsesPositiveAmountsForEverySupportedCurrency() {
        Currency.entries.forEach { currency ->
            val result = OpeningBalanceFormMapper.parseAmount("1250.50", currency)
            assertEquals(Money(125_050L, currency), success(result))
        }
    }

    @Test
    fun parsesNegativeAmountsForEverySupportedCurrency() {
        Currency.entries.forEach { currency ->
            val result = OpeningBalanceFormMapper.parseAmount("-250.75", currency)
            assertEquals(Money(-25_075L, currency), success(result))
        }
    }

    @Test
    fun acceptsExplicitZeroAndNormalizesNegativeZeroToZeroMinorUnits() {
        val zeroInputs = listOf("0", "0.0", "0.00", "+0", "+0.00", "-0", "-0.0", "-0.00", "-0.000")
        Currency.entries.forEach { currency ->
            zeroInputs.forEach { input ->
                val result = OpeningBalanceFormMapper.parseAmount(input, currency)
                assertEquals(Money(0L, currency), success(result))
            }
        }
    }

    @Test
    fun rejectsNullBlankAndWhitespaceOnlyInput() {
        listOf(null, "", "   ", "\t\n ").forEach { input ->
            assertError(
                OpeningBalanceFormMapper.parseAmount(input, Currency.EGP),
                OpeningBalanceAmountError.BlankAmount
            )
        }
    }

    @Test
    fun trimsLeadingAndTrailingWhitespaceAroundValidSignedAmounts() {
        assertEquals(
            Money(10_025L, Currency.EGP),
            success(OpeningBalanceFormMapper.parseAmount("  100.25  ", Currency.EGP))
        )
        assertEquals(
            Money(-10_025L, Currency.USD),
            success(OpeningBalanceFormMapper.parseAmount("\t-100.25\n", Currency.USD))
        )
        assertEquals(
            Money(0L, Currency.SAR),
            success(OpeningBalanceFormMapper.parseAmount("  -0.00  ", Currency.SAR))
        )
    }

    @Test
    fun rejectsInvalidDecimalSyntax() {
        listOf("abc", "12.3.4", "1,000.00", "100 EGP", "USD 10", "1 000", "--5", ".", "-.").forEach { input ->
            assertError(
                OpeningBalanceFormMapper.parseAmount(input, Currency.EGP),
                OpeningBalanceAmountError.InvalidDecimal
            )
        }
    }

    @Test
    fun appliesHalfUpRoundingForExtraFractionalDigits() {
        Currency.entries.forEach { currency ->
            assertEquals(Money(101L, currency), success(OpeningBalanceFormMapper.parseAmount("1.005", currency)))
            assertEquals(Money(100L, currency), success(OpeningBalanceFormMapper.parseAmount("1.004", currency)))
            assertEquals(Money(-101L, currency), success(OpeningBalanceFormMapper.parseAmount("-1.005", currency)))
            assertEquals(Money(-100L, currency), success(OpeningBalanceFormMapper.parseAmount("-1.004", currency)))
            assertEquals(Money(1L, currency), success(OpeningBalanceFormMapper.parseAmount("0.005", currency)))
            assertEquals(Money(-1L, currency), success(OpeningBalanceFormMapper.parseAmount("-0.005", currency)))
        }
    }

    @Test
    fun rejectsNonZeroInputsThatRoundToZero() {
        listOf("0.004", "-0.004", "0.0001", "-0.0001").forEach { input ->
            Currency.entries.forEach { currency ->
                assertError(
                    OpeningBalanceFormMapper.parseAmount(input, currency),
                    OpeningBalanceAmountError.AmountRoundsToZero
                )
            }
        }
    }

    @Test
    fun acceptsExactLongBoundsAndRejectsPositiveAndNegativeOverflow() {
        Currency.entries.forEach { currency ->
            assertEquals(
                Money(Long.MAX_VALUE, currency),
                success(OpeningBalanceFormMapper.parseAmount("92233720368547758.07", currency))
            )
            assertEquals(
                Money(Long.MIN_VALUE, currency),
                success(OpeningBalanceFormMapper.parseAmount("-92233720368547758.08", currency))
            )

            listOf("92233720368547758.08", "92233720368547758.075", "99999999999999999999").forEach { input ->
                assertError(
                    OpeningBalanceFormMapper.parseAmount(input, currency),
                    OpeningBalanceAmountError.AmountOverflow
                )
            }
            listOf("-92233720368547758.09", "-92233720368547758.085", "-99999999999999999999").forEach { input ->
                assertError(
                    OpeningBalanceFormMapper.parseAmount(input, currency),
                    OpeningBalanceAmountError.AmountOverflow
                )
            }
        }
    }

    @Test
    fun preservesExactPrecisionBeyondDoubleSignificand() {
        // 18 significant decimal digits exceed IEEE 754 Double precision (53 bits).
        assertEquals(
            Money(10_000_000_000_000_001L, Currency.EGP),
            success(OpeningBalanceFormMapper.parseAmount("100000000000000.01", Currency.EGP))
        )
        assertEquals(
            Money(-10_000_000_000_000_001L, Currency.USD),
            success(OpeningBalanceFormMapper.parseAmount("-100000000000000.01", Currency.USD))
        )
        assertEquals(
            Money(1_999L, Currency.SAR),
            success(OpeningBalanceFormMapper.parseAmount("19.99", Currency.SAR))
        )
    }

    private fun success(result: OpeningBalanceAmountResult): Money {
        assertTrue("Expected success, got $result", result is OpeningBalanceAmountResult.Success)
        return (result as OpeningBalanceAmountResult.Success).amount
    }

    private fun assertError(
        result: OpeningBalanceAmountResult,
        expected: OpeningBalanceAmountError
    ) {
        assertTrue("Expected $expected, got $result", result is OpeningBalanceAmountResult.Failure)
        assertEquals(expected, (result as OpeningBalanceAmountResult.Failure).error)
    }
}
