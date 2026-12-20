package com.ward.expensetracker.domain.usecase

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.CurrencyMismatchException
import com.ward.expensetracker.domain.model.DuplicateLedgerEntryException
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.MultipleOpeningBalancesException
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.domain.model.UnknownAccountReferenceException
import java.math.BigDecimal
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class CalculateAccountBalancesUseCaseTest {
    private val useCase = CalculateAccountBalancesUseCase()

    @Test
    fun emptyAccountsReturnZeroInFixedCurrencyWithNoCombinedTotal() {
        val egp = account("egp", Currency.EGP)
        val usd = account("usd", Currency.USD)

        val result = useCase(accounts = listOf(egp, usd), transactions = emptyList())

        assertEquals(
            mapOf("egp" to Money(0L, Currency.EGP), "usd" to Money(0L, Currency.USD)),
            result.balancesByAccountId
        )
        assertEquals(
            mapOf(Currency.EGP to Money(0L, Currency.EGP), Currency.USD to Money(0L, Currency.USD)),
            result.totalsByCurrency
        )
        assertFalse(result.totalsByCurrency.containsKey(Currency.SAR))
    }

    @Test
    fun calculatesIncomeExpenseSameCurrencyTransferAndTransferFee() {
        val wallet = account("wallet", Currency.EGP)
        val bank = account("bank", Currency.EGP)

        val txIncome = income("inc-1", "bank", 100_000L, Currency.EGP)
        val txExpense = expense("exp-1", "bank", 15_000L, Currency.EGP)
        val txTransfer = transfer(
            id = "tr-1",
            sourceId = "bank",
            destId = "wallet",
            sent = Money(30_000L, Currency.EGP),
            received = Money(30_000L, Currency.EGP)
        )
        val txFee = expense("fee-1", "bank", 250L, Currency.EGP, transferFeeForId = "tr-1")

        val result = useCase(
            accounts = listOf(wallet, bank),
            transactions = listOf(txIncome, txExpense, txTransfer, txFee)
        )

        // bank: +1000.00 - 150.00 - 300.00 - 2.50 = 547.50 EGP
        // wallet: +300.00 EGP
        // total EGP: 847.50 EGP
        assertEquals(Money(54_750L, Currency.EGP), result.balancesByAccountId["bank"])
        assertEquals(Money(30_000L, Currency.EGP), result.balancesByAccountId["wallet"])
        assertEquals(Money(84_750L, Currency.EGP), result.totalsByCurrency[Currency.EGP])
    }

    @Test
    fun crossCurrencyTransferUsesExactStoredAmountsAndIgnoresRateForCalculation() {
        val usd = account("usd", Currency.USD)
        val egp = account("egp", Currency.EGP)

        // Applied rate is intentionally 49.00 while actual received amount reflects 50.00 per USD.
        val crossTransfer = transfer(
            id = "tr-fx",
            sourceId = "usd",
            destId = "egp",
            sent = Money(10_000L, Currency.USD),
            received = Money(500_000L, Currency.EGP),
            rate = TransferRateSnapshot(Currency.USD, Currency.EGP, BigDecimal("49"), T1)
        )

        val result = useCase(
            accounts = listOf(usd, egp),
            transactions = listOf(
                income("seed-usd", "usd", 25_000L, Currency.USD),
                crossTransfer
            )
        )

        assertEquals(Money(15_000L, Currency.USD), result.balancesByAccountId["usd"])
        assertEquals(Money(500_000L, Currency.EGP), result.balancesByAccountId["egp"])
        assertEquals(Money(15_000L, Currency.USD), result.totalsByCurrency[Currency.USD])
        assertEquals(Money(500_000L, Currency.EGP), result.totalsByCurrency[Currency.EGP])
    }

    @Test
    fun excludesVoidedTransactionsAndFeesLinkedToVoidedTransfersEvenWhenParentOutsideCutoff() {
        val egp = account("egp", Currency.EGP)
        val bank = account("bank", Currency.EGP)

        val validIncome = income("inc-ok", "egp", 50_000L, Currency.EGP, occurredAt = T1)
        val voidedIncome = income("inc-void", "egp", 20_000L, Currency.EGP, occurredAt = T1, voidedAt = T2)
        val voidedExpense = expense("exp-void", "egp", 10_000L, Currency.EGP, occurredAt = T1, voidedAt = T2)
        val voidedTransfer = transfer(
            id = "tr-void",
            sourceId = "egp",
            destId = "bank",
            sent = Money(15_000L, Currency.EGP),
            received = Money(15_000L, Currency.EGP),
            occurredAt = T3, // Later than asOfExclusive=T2, still voids its linked fee.
            voidedAt = T4
        )
        val linkedFeeBeforeCutoff = expense(
            id = "fee-orphan",
            accountId = "egp",
            minorUnits = 500L,
            currency = Currency.EGP,
            occurredAt = T1,
            transferFeeForId = "tr-void"
        )

        val result = useCase(
            accounts = listOf(egp, bank),
            transactions = listOf(validIncome, voidedIncome, voidedExpense, voidedTransfer, linkedFeeBeforeCutoff),
            asOfExclusive = T2
        )

        assertEquals(Money(50_000L, Currency.EGP), result.balancesByAccountId["egp"])
        assertEquals(Money(0L, Currency.EGP), result.balancesByAccountId["bank"])
    }

    @Test
    fun respectsOpeningBalancesNegativeValuesAndAsOfExclusiveCutoff() {
        val cash = account("cash", Currency.EGP)
        val card = account("card", Currency.SAR)

        val obCashAtT1 = OpeningBalance("ob-cash", "cash", Money(20_000L, Currency.EGP), T1, T1)
        val obCardAtT2 = OpeningBalance("ob-card", "card", Money(-5_000L, Currency.SAR), T2, T2)

        val txBeforeT2 = income("tx-1", "cash", 10_000L, Currency.EGP, occurredAt = T1)
        val txAtT2 = expense("tx-2", "cash", 3_000L, Currency.EGP, occurredAt = T2)
        val txAfterT2 = income("tx-3", "card", 8_000L, Currency.SAR, occurredAt = T3)

        val atT2 = useCase(
            accounts = listOf(cash, card),
            transactions = listOf(txBeforeT2, txAtT2, txAfterT2),
            openingBalances = listOf(obCashAtT1, obCardAtT2),
            asOfExclusive = T2
        )

        assertEquals(Money(30_000L, Currency.EGP), atT2.balancesByAccountId["cash"])
        // obCardAtT2 has effectiveAt == asOfExclusive (T2), so it is excluded.
        assertEquals(Money(0L, Currency.SAR), atT2.balancesByAccountId["card"])

        val full = useCase(
            accounts = listOf(cash, card),
            transactions = listOf(txBeforeT2, txAtT2, txAfterT2),
            openingBalances = listOf(obCashAtT1, obCardAtT2),
            asOfExclusive = null
        )

        assertEquals(Money(27_000L, Currency.EGP), full.balancesByAccountId["cash"])
        assertEquals(Money(3_000L, Currency.SAR), full.balancesByAccountId["card"])
    }

    @Test
    fun retainsArchivedAccountBalanceAndIncludesItInCurrencyTotals() {
        val active = account("active", Currency.EGP)
        val archived = account("archived", Currency.EGP, archivedAt = T3)

        val result = useCase(
            accounts = listOf(active, archived),
            transactions = listOf(
                income("inc-active", "active", 10_000L, Currency.EGP, occurredAt = T1),
                income("inc-archived", "archived", 40_000L, Currency.EGP, occurredAt = T1),
                expense("exp-archived", "archived", 5_000L, Currency.EGP, occurredAt = T2)
            )
        )

        assertEquals(Money(10_000L, Currency.EGP), result.balancesByAccountId["active"])
        assertEquals(Money(35_000L, Currency.EGP), result.balancesByAccountId["archived"])
        assertEquals(Money(45_000L, Currency.EGP), result.totalsByCurrency[Currency.EGP])
    }

    @Test
    fun separatesMultipleCurrenciesWithoutConvertingOrMixing() {
        val egp = account("egp", Currency.EGP)
        val sar = account("sar", Currency.SAR)
        val usd = account("usd", Currency.USD)

        val result = useCase(
            accounts = listOf(egp, sar, usd),
            transactions = listOf(
                income("i1", "egp", 100_000L, Currency.EGP),
                income("i2", "sar", 50_000L, Currency.SAR),
                expense("e1", "usd", 12_345L, Currency.USD)
            )
        )

        assertEquals(
            mapOf(
                Currency.EGP to Money(100_000L, Currency.EGP),
                Currency.SAR to Money(50_000L, Currency.SAR),
                Currency.USD to Money(-12_345L, Currency.USD)
            ),
            result.totalsByCurrency
        )
    }

    @Test
    fun throwsArithmeticExceptionOnAccountAndCurrencyTotalOverflow() {
        val a = account("a", Currency.EGP)
        val b = account("b", Currency.EGP)

        assertThrows(ArithmeticException::class.java) {
            useCase(
                accounts = listOf(a),
                transactions = listOf(
                    income("i1", "a", Long.MAX_VALUE, Currency.EGP),
                    income("i2", "a", 1L, Currency.EGP)
                )
            )
        }

        assertThrows(ArithmeticException::class.java) {
            useCase(
                accounts = listOf(a, b),
                transactions = listOf(
                    income("i1", "a", Long.MAX_VALUE, Currency.EGP),
                    income("i2", "b", 1L, Currency.EGP)
                )
            )
        }
    }

    @Test
    fun rejectsMalformedOrInconsistentLedgerReferences() {
        val egp = account("egp", Currency.EGP)
        val usd = account("usd", Currency.USD)
        val other = account("other", Currency.EGP)

        // Duplicate account ID
        assertThrows(DuplicateLedgerEntryException::class.java) {
            useCase(accounts = listOf(egp, account("egp", Currency.EGP)), transactions = emptyList())
        }

        // Duplicate opening balance ID
        assertThrows(DuplicateLedgerEntryException::class.java) {
            useCase(
                accounts = listOf(egp, other),
                transactions = emptyList(),
                openingBalances = listOf(
                    OpeningBalance("ob-1", "egp", Money(100L, Currency.EGP), T1, T1),
                    OpeningBalance("ob-1", "other", Money(100L, Currency.EGP), T1, T1)
                )
            )
        }

        // Multiple opening balances for same account
        assertThrows(MultipleOpeningBalancesException::class.java) {
            useCase(
                accounts = listOf(egp),
                transactions = emptyList(),
                openingBalances = listOf(
                    OpeningBalance("ob-1", "egp", Money(100L, Currency.EGP), T1, T1),
                    OpeningBalance("ob-2", "egp", Money(200L, Currency.EGP), T2, T2)
                )
            )
        }

        // Unknown account on opening balance
        assertThrows(UnknownAccountReferenceException::class.java) {
            useCase(
                accounts = listOf(egp),
                transactions = emptyList(),
                openingBalances = listOf(OpeningBalance("ob-1", "missing", Money(100L, Currency.EGP), T1, T1))
            )
        }

        // Currency mismatch on opening balance
        assertThrows(CurrencyMismatchException::class.java) {
            useCase(
                accounts = listOf(egp),
                transactions = emptyList(),
                openingBalances = listOf(OpeningBalance("ob-1", "egp", Money(100L, Currency.USD), T1, T1))
            )
        }

        // Unknown account on transaction
        assertThrows(UnknownAccountReferenceException::class.java) {
            useCase(accounts = listOf(egp), transactions = listOf(income("i1", "missing", 100L, Currency.EGP)))
        }

        // Currency mismatch on transaction
        assertThrows(CurrencyMismatchException::class.java) {
            useCase(accounts = listOf(egp), transactions = listOf(income("i1", "egp", 100L, Currency.USD)))
        }

        // Duplicate transaction ID
        assertThrows(DuplicateLedgerEntryException::class.java) {
            useCase(
                accounts = listOf(egp),
                transactions = listOf(
                    income("dup", "egp", 100L, Currency.EGP),
                    income("dup", "egp", 200L, Currency.EGP)
                )
            )
        }

        // Fee referencing missing transfer
        assertThrows(InconsistentTransferFeeException::class.java) {
            useCase(
                accounts = listOf(egp),
                transactions = listOf(expense("fee", "egp", 100L, Currency.EGP, transferFeeForId = "missing"))
            )
        }

        // Fee referencing non-transfer parent
        assertThrows(InconsistentTransferFeeException::class.java) {
            useCase(
                accounts = listOf(egp),
                transactions = listOf(
                    income("inc-parent", "egp", 500L, Currency.EGP),
                    expense("fee", "egp", 100L, Currency.EGP, transferFeeForId = "inc-parent")
                )
            )
        }

        // Fee referencing different source account
        assertThrows(InconsistentTransferFeeException::class.java) {
            useCase(
                accounts = listOf(egp, other),
                transactions = listOf(
                    transfer("tr", "egp", "other", Money(500L, Currency.EGP), Money(500L, Currency.EGP)),
                    expense("fee", "other", 100L, Currency.EGP, transferFeeForId = "tr")
                )
            )
        }

        // Fee referencing different currency
        assertThrows(InconsistentTransferFeeException::class.java) {
            useCase(
                accounts = listOf(egp, usd),
                transactions = listOf(
                    transfer(
                        "tr",
                        "egp",
                        "usd",
                        Money(5000L, Currency.EGP),
                        Money(100L, Currency.USD),
                        rate = TransferRateSnapshot(Currency.EGP, Currency.USD, BigDecimal("0.02"), T1)
                    ),
                    expense("fee", "egp", 100L, Currency.USD, transferFeeForId = "tr")
                )
            )
        }
    }

    private fun account(id: String, currency: Currency, archivedAt: Instant? = null) = Account(
        id = id,
        name = id,
        type = AccountType.BANK,
        currency = currency,
        createdAt = T0,
        updatedAt = T0,
        archivedAt = archivedAt
    )

    private fun income(
        id: String,
        accountId: String,
        minorUnits: Long,
        currency: Currency,
        occurredAt: Instant = T1,
        voidedAt: Instant? = null
    ) = IncomeTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = T0,
        voidedAt = voidedAt,
        destinationAccountId = accountId,
        amount = Money(minorUnits, currency),
        reportingRate = defaultRate(currency)
    )

    private fun expense(
        id: String,
        accountId: String,
        minorUnits: Long,
        currency: Currency,
        occurredAt: Instant = T1,
        voidedAt: Instant? = null,
        transferFeeForId: String? = null
    ) = ExpenseTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = T0,
        voidedAt = voidedAt,
        sourceAccountId = accountId,
        amount = Money(minorUnits, currency),
        categoryId = "cat",
        transferFeeForId = transferFeeForId,
        reportingRate = defaultRate(currency)
    )

    private fun transfer(
        id: String,
        sourceId: String,
        destId: String,
        sent: Money,
        received: Money,
        rate: TransferRateSnapshot? = null,
        occurredAt: Instant = T1,
        voidedAt: Instant? = null
    ) = TransferTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = T0,
        voidedAt = voidedAt,
        sourceAccountId = sourceId,
        destinationAccountId = destId,
        sentAmount = sent,
        receivedAmount = received,
        appliedRate = rate
    )

    private fun defaultRate(currency: Currency) = ReportingRateSnapshot(
        currency = currency,
        egpPerUnit = if (currency == Currency.EGP) BigDecimal.ONE else BigDecimal("50"),
        recordedAt = T0
    )

    private companion object {
        val T0: Instant = Instant.parse("2026-12-01T00:00:00Z")
        val T1: Instant = Instant.parse("2026-12-05T10:00:00Z")
        val T2: Instant = Instant.parse("2026-12-10T10:00:00Z")
        val T3: Instant = Instant.parse("2026-12-15T10:00:00Z")
        val T4: Instant = Instant.parse("2026-12-20T10:00:00Z")
    }
}
