package com.ward.expensetracker.domain.model

import java.math.BigDecimal
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class DomainModelTest {
    @Test
    fun moneyConvertsMajorUnitsToMinorUnits() {
        assertEquals(Money(12345L, Currency.EGP), Money.fromMajorUnits(BigDecimal("123.45"), Currency.EGP))
    }

    @Test
    fun moneyRoundsHalfUp() {
        assertEquals(Money(124L, Currency.EGP), Money.fromMajorUnits(BigDecimal("1.235"), Currency.EGP))
        assertEquals(Money(-124L, Currency.EGP), Money.fromMajorUnits(BigDecimal("-1.235"), Currency.EGP))
    }

    @Test
    fun moneyThrowsWhenMinorUnitsOverflowLong() {
        assertThrows(ArithmeticException::class.java) {
            Money.fromMajorUnits(BigDecimal("92233720368547758.08"), Currency.EGP)
        }
    }

    @Test
    fun exchangeRatesMustBePositive() {
        assertThrows(IllegalArgumentException::class.java) {
            ReportingRateSnapshot(Currency.USD, BigDecimal.ZERO, instant)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TransferRateSnapshot(Currency.USD, Currency.EGP, BigDecimal("-1"), instant)
        }
    }

    @Test
    fun exchangeRatesAllowAtMostEightDecimalPlaces() {
        ReportingRateSnapshot(Currency.USD, BigDecimal("50.12345678"), instant)
        TransferRateSnapshot(Currency.USD, Currency.SAR, BigDecimal("3.75000000"), instant)

        assertThrows(IllegalArgumentException::class.java) {
            ReportingRateSnapshot(Currency.USD, BigDecimal("50.123456789"), instant)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TransferRateSnapshot(Currency.USD, Currency.SAR, BigDecimal("3.750000001"), instant)
        }
    }

    @Test
    fun egpReportingRateMustEqualOne() {
        ReportingRateSnapshot(Currency.EGP, BigDecimal("1.000"), instant)
        assertThrows(IllegalArgumentException::class.java) {
            ReportingRateSnapshot(Currency.EGP, BigDecimal("1.01"), instant)
        }
    }

    @Test
    fun transactionModelsDoNotExposeUpdatedAt() {
        val transactionTypes = listOf(
            Transaction::class.java,
            IncomeTransaction::class.java,
            ExpenseTransaction::class.java,
            TransferTransaction::class.java
        )
        transactionTypes.forEach { type ->
            assertFalse(type.methods.any { it.name == "getUpdatedAt" })
        }
    }

    @Test
    fun transferRejectsIdenticalAccountIds() {
        assertThrows(IllegalArgumentException::class.java) {
            transfer(source = "cash", destination = "cash")
        }
    }

    @Test
    fun sameCurrencyTransferRequiresEqualAmounts() {
        assertThrows(IllegalArgumentException::class.java) {
            transfer(sent = Money(100L, Currency.EGP), received = Money(99L, Currency.EGP))
        }
    }

    @Test
    fun crossCurrencyTransferRejectsRateWithWrongDirection() {
        assertThrows(IllegalArgumentException::class.java) {
            transfer(
                sent = Money(100L, Currency.USD),
                received = Money(375L, Currency.SAR),
                rate = TransferRateSnapshot(Currency.SAR, Currency.USD, BigDecimal("0.27"), instant)
            )
        }
    }

    @Test
    fun crossCurrencyTransferPreservesEnteredAmountsWithoutRecalculatingFromRate() {
        val sent = Money(10_000L, Currency.USD)
        val received = Money(300L, Currency.SAR)
        val rate = TransferRateSnapshot(Currency.USD, Currency.SAR, BigDecimal("3.75"), instant)

        val result = transfer(sent = sent, received = received, rate = rate)

        assertEquals(sent, result.sentAmount)
        assertEquals(received, result.receivedAmount)
        assertEquals(rate, result.appliedRate)
    }

    @Test
    fun transactionsRequirePositiveAmounts() {
        assertThrows(IllegalArgumentException::class.java) {
            income(amount = Money(0L, Currency.EGP))
        }
        assertThrows(IllegalArgumentException::class.java) {
            expense(amount = Money(-1L, Currency.EGP))
        }
        assertThrows(IllegalArgumentException::class.java) {
            transfer(sent = Money(0L, Currency.EGP), received = Money(0L, Currency.EGP))
        }
    }

    @Test
    fun transferFeeIsASeparateExpenseTransaction() {
        val fee = expense(
            id = "fee-1",
            sourceAccountId = "cash",
            categoryId = "bank-fees",
            amount = Money(25L, Currency.EGP),
            transferFeeForId = "transfer-1"
        )

        assertEquals("transfer-1", fee.transferFeeForId)
        assertEquals(Money(25L, Currency.EGP), fee.amount)
        assertEquals("bank-fees", fee.categoryId)
        assertEquals(Currency.EGP, fee.reportingRate.currency)
    }

    @Test
    fun transferFeeRequiresMatchingReportingRateCurrency() {
        assertThrows(IllegalArgumentException::class.java) {
            expense(
                amount = Money(25L, Currency.EGP),
                transferFeeForId = "transfer-1",
                reportingRate = ReportingRateSnapshot(Currency.USD, BigDecimal("50"), instant)
            )
        }
    }

    @Test
    fun balanceAdjustmentRejectsZeroAmount() {
        assertThrows(IllegalArgumentException::class.java) {
            BalanceAdjustment("adj-1", "cash", Money(0L, Currency.EGP), instant, instant, "Correction")
        }
    }

    @Test
    fun requiredIdentifiersNamesAndReasonsMustNotBeBlank() {
        assertThrows(IllegalArgumentException::class.java) {
            account(id = " ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            account(name = " ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            category(id = "")
        }
        assertThrows(IllegalArgumentException::class.java) {
            category(name = " ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            income(id = " ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            expense(categoryId = " ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            OpeningBalance("opening-1", " ", Money(1L, Currency.EGP), instant, instant)
        }
        assertThrows(IllegalArgumentException::class.java) {
            BalanceAdjustment("adj-1", "cash", Money(1L, Currency.EGP), instant, instant, " ")
        }
    }

    @Test
    fun invalidTimestampOrderingIsRejectedButBackdatedTransactionsAreAllowed() {
        assertThrows(IllegalArgumentException::class.java) {
            account(createdAt = instant, updatedAt = earlier)
        }
        assertThrows(IllegalArgumentException::class.java) {
            category(createdAt = instant, archivedAt = earlier)
        }
        assertThrows(IllegalArgumentException::class.java) {
            account(createdAt = earlier, updatedAt = instant, archivedAt = earlier)
        }
        assertThrows(IllegalArgumentException::class.java) {
            income(createdAt = instant, voidedAt = earlier)
        }

        val backdated = income(occurredAt = earlier, createdAt = instant)
        assertEquals(earlier, backdated.occurredAt)
    }

    @Test
    fun voidingIsRetainedOnTransaction() {
        val voided = transfer(voidedAt = instant)
        assertEquals(instant, voided.voidedAt)
        assertNull(transfer().voidedAt)
    }

    private fun account(
        id: String = "cash",
        name: String = "Cash",
        createdAt: Instant = instant,
        updatedAt: Instant = instant,
        archivedAt: Instant? = null
    ) = Account(id, name, AccountType.CASH, Currency.EGP, createdAt, updatedAt, archivedAt)

    private fun category(
        id: String = "food",
        name: String = "Food",
        createdAt: Instant = instant,
        updatedAt: Instant = instant,
        archivedAt: Instant? = null
    ) = Category(id, name, CategoryType.EXPENSE, createdAt, updatedAt, archivedAt)

    private fun income(
        id: String = "income-1",
        occurredAt: Instant = instant,
        createdAt: Instant = instant,
        voidedAt: Instant? = null,
        amount: Money = Money(100L, Currency.EGP)
    ) = IncomeTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = createdAt,
        destinationAccountId = "cash",
        amount = amount,
        reportingRate = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, instant),
        voidedAt = voidedAt
    )

    private fun expense(
        id: String = "expense-1",
        sourceAccountId: String = "cash",
        categoryId: String = "food",
        amount: Money = Money(100L, Currency.EGP),
        reportingRate: ReportingRateSnapshot = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, instant),
        transferFeeForId: String? = null
    ) = ExpenseTransaction(
        id = id,
        occurredAt = instant,
        createdAt = instant,
        sourceAccountId = sourceAccountId,
        amount = amount,
        categoryId = categoryId,
        reportingRate = reportingRate,
        transferFeeForId = transferFeeForId
    )

    private fun transfer(
        id: String = "transfer-1",
        source: String = "cash",
        destination: String = "bank",
        sent: Money = Money(100L, Currency.EGP),
        received: Money = sent,
        rate: TransferRateSnapshot? = null,
        voidedAt: Instant? = null
    ) = TransferTransaction(
        id = id,
        occurredAt = instant,
        createdAt = instant,
        voidedAt = voidedAt,
        sourceAccountId = source,
        destinationAccountId = destination,
        sentAmount = sent,
        receivedAmount = received,
        appliedRate = rate
    )

    private companion object {
        val instant: Instant = Instant.parse("2026-12-15T00:00:00Z")
        val earlier: Instant = Instant.parse("2026-12-14T00:00:00Z")
    }
}
