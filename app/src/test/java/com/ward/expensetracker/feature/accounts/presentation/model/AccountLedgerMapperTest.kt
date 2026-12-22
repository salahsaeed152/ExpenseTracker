package com.ward.expensetracker.feature.accounts.presentation.model

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.transactions.presentation.model.AccountImpactDirection
import com.ward.expensetracker.feature.transactions.presentation.model.LinkedTransferFeeStatus
import com.ward.expensetracker.feature.transactions.presentation.model.LinkedTransferFeeUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionAccountImpact
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryItemUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTitle
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTypeFilter
import com.ward.expensetracker.feature.transactions.presentation.model.TransferAccountPerspective
import com.ward.expensetracker.feature.transactions.presentation.model.TransferRateUiModel
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountLedgerMapperTest {
    @Test
    fun mapsPositiveNegativeAndZeroOpeningBalancesWithExpectedSigns() {
        val egpAccount = account(id = "acc-egp", name = "Cash", currency = Currency.EGP)
        val usdAccount = account(id = "acc-usd", name = "USD Card", currency = Currency.USD)
        val sarAccount = account(id = "acc-sar", name = "SAR Vault", currency = Currency.SAR)

        val positiveOb = openingBalance("ob-pos", egpAccount.id, Money(100_000L, Currency.EGP))
        val negativeOb = openingBalance("ob-neg", usdAccount.id, Money(-25_000L, Currency.USD))
        val zeroOb = openingBalance("ob-zero", sarAccount.id, Money(0L, Currency.SAR))

        assertEquals("+1,000.00 EGP", AccountLedgerMapper.formatOpeningBalance(positiveOb.amount))
        assertEquals("-250.00 USD", AccountLedgerMapper.formatOpeningBalance(negativeOb.amount))
        assertEquals("0.00 SAR", AccountLedgerMapper.formatOpeningBalance(zeroOb.amount))

        val posSummary = AccountLedgerMapper.mapOpeningBalanceSummary(positiveOb)
        assertEquals("ob-pos", posSummary.id)
        assertEquals(MoneyUiModel(100_000L, Currency.EGP), posSummary.amount)
        assertEquals("+1,000.00 EGP", posSummary.formattedAmount)

        val posEntry = AccountLedgerMapper.map(
            account = egpAccount,
            transactions = emptyList(),
            openingBalance = positiveOb,
            accountsById = mapOf(egpAccount.id to egpAccount),
            categoriesById = emptyMap()
        ).single() as AccountLedgerEntryUiModel.OpeningBalanceEntry
        assertEquals("ob_ob-pos", posEntry.stableKey)
        assertEquals("Cash", posEntry.accountName)
        assertEquals("+1,000.00 EGP", posEntry.formattedAmount)
        assertTrue(posEntry.isPositive)
        assertFalse(posEntry.isNegative)
        assertFalse(posEntry.isZero)

        val negEntry = AccountLedgerMapper.map(
            account = usdAccount,
            transactions = emptyList(),
            openingBalance = negativeOb,
            accountsById = mapOf(usdAccount.id to usdAccount),
            categoriesById = emptyMap()
        ).single() as AccountLedgerEntryUiModel.OpeningBalanceEntry
        assertEquals("-250.00 USD", negEntry.formattedAmount)
        assertFalse(negEntry.isPositive)
        assertTrue(negEntry.isNegative)
        assertFalse(negEntry.isZero)

        val zeroEntry = AccountLedgerMapper.map(
            account = sarAccount,
            transactions = emptyList(),
            openingBalance = zeroOb,
            accountsById = mapOf(sarAccount.id to sarAccount),
            categoriesById = emptyMap()
        ).single() as AccountLedgerEntryUiModel.OpeningBalanceEntry
        assertEquals("0.00 SAR", zeroEntry.formattedAmount)
        assertFalse(zeroEntry.isPositive)
        assertFalse(zeroEntry.isNegative)
        assertTrue(zeroEntry.isZero)
    }

    @Test
    fun omitsOpeningBalanceWhenNullOrBelongingToAnotherAccount() {
        val account = account(id = "acc-1", name = "Main")
        val inc = income(id = "inc-1", accountId = account.id)
        val otherOb = openingBalance(id = "ob-other", accountId = "acc-2", amount = Money(5_000L, Currency.EGP))

        val withNullOb = AccountLedgerMapper.map(
            account = account,
            transactions = listOf(inc),
            openingBalance = null,
            accountsById = mapOf(account.id to account),
            categoriesById = emptyMap()
        )
        assertEquals(listOf("tx_inc-1"), withNullOb.map { it.stableKey })

        val withMismatchedOb = AccountLedgerMapper.map(
            account = account,
            transactions = listOf(inc),
            openingBalance = otherOb,
            accountsById = mapOf(account.id to account),
            categoriesById = emptyMap()
        )
        assertEquals(listOf("tx_inc-1"), withMismatchedOb.map { it.stableKey })
    }

    @Test
    fun mapsIncomeAndExpenseSignsAndAccountImpactFromAccountPerspective() {
        val account = account(id = "acc-egp", name = "Wallet", currency = Currency.EGP)
        val salary = category(id = "cat-salary", name = "Salary", type = CategoryType.INCOME)
        val food = category(id = "cat-food", name = "Food", type = CategoryType.EXPENSE)

        val inc = income(
            id = "inc-1",
            accountId = account.id,
            amount = Money(25_000L, Currency.EGP),
            categoryId = salary.id,
            occurredAt = BASE_TIME.plusSeconds(60)
        )
        val exp = expense(
            id = "exp-1",
            accountId = account.id,
            amount = Money(7_550L, Currency.EGP),
            categoryId = food.id,
            occurredAt = BASE_TIME
        )

        val entries = AccountLedgerMapper.map(
            account = account,
            transactions = listOf(inc, exp),
            openingBalance = null,
            accountsById = mapOf(account.id to account),
            categoriesById = mapOf(salary.id to salary, food.id to food)
        )

        val incItem = (entries[0] as AccountLedgerEntryUiModel.TransactionEntry).item
            as TransactionHistoryItemUiModel.Income
        assertEquals("+250.00 EGP", incItem.primaryAmountDisplay)
        assertEquals(
            TransactionAccountImpact(
                direction = AccountImpactDirection.INFLOW,
                amount = MoneyUiModel(25_000L, Currency.EGP),
                formattedDisplay = "+250.00 EGP"
            ),
            incItem.accountImpact
        )

        val expItem = (entries[1] as AccountLedgerEntryUiModel.TransactionEntry).item
            as TransactionHistoryItemUiModel.Expense
        assertEquals("-75.50 EGP", expItem.primaryAmountDisplay)
        assertEquals(
            TransactionAccountImpact(
                direction = AccountImpactDirection.OUTFLOW,
                amount = MoneyUiModel(7_550L, Currency.EGP),
                formattedDisplay = "-75.50 EGP"
            ),
            expItem.accountImpact
        )
    }

    @Test
    fun mapsSameCurrencyTransfersFromOutgoingAndIncomingPerspectives() {
        val src = account(id = "src", name = "Cash", currency = Currency.EGP)
        val dst = account(id = "dst", name = "Bank", currency = Currency.EGP)
        val transfer = sameCurrencyTransfer(
            id = "tr-same",
            sourceId = src.id,
            destinationId = dst.id,
            amount = Money(15_000L, Currency.EGP)
        )
        val accounts = mapOf(src.id to src, dst.id to dst)

        val outgoing = ((AccountLedgerMapper.map(
            account = src,
            transactions = listOf(transfer),
            openingBalance = null,
            accountsById = accounts,
            categoriesById = emptyMap()
        ).single() as AccountLedgerEntryUiModel.TransactionEntry).item) as TransactionHistoryItemUiModel.Transfer
        assertEquals(TransferAccountPerspective.OUTGOING, outgoing.accountPerspective)
        assertEquals("-150.00 EGP", outgoing.primaryAmountDisplay)
        assertNull(outgoing.secondaryAmountDisplay)
        assertEquals(AccountImpactDirection.OUTFLOW, outgoing.accountImpact?.direction)

        val incoming = ((AccountLedgerMapper.map(
            account = dst,
            transactions = listOf(transfer),
            openingBalance = null,
            accountsById = accounts,
            categoriesById = emptyMap()
        ).single() as AccountLedgerEntryUiModel.TransactionEntry).item) as TransactionHistoryItemUiModel.Transfer
        assertEquals(TransferAccountPerspective.INCOMING, incoming.accountPerspective)
        assertEquals("+150.00 EGP", incoming.primaryAmountDisplay)
        assertNull(incoming.secondaryAmountDisplay)
        assertEquals(AccountImpactDirection.INFLOW, incoming.accountImpact?.direction)
    }

    @Test
    fun mapsCrossCurrencyTransfersWithPerspectiveAmountsAndPreservesAppliedRate() {
        val usdAcc = account(id = "usd", name = "USD Wallet", currency = Currency.USD)
        val egpAcc = account(id = "egp", name = "EGP Bank", currency = Currency.EGP)
        val rate = TransferRateSnapshot(
            fromCurrency = Currency.USD,
            toCurrency = Currency.EGP,
            toPerFrom = BigDecimal("50.00"),
            appliedAt = BASE_TIME
        )
        val transfer = TransferTransaction(
            id = "tr-fx",
            occurredAt = BASE_TIME,
            createdAt = BASE_TIME,
            sourceAccountId = usdAcc.id,
            destinationAccountId = egpAcc.id,
            sentAmount = Money(10_000L, Currency.USD),
            receivedAmount = Money(500_000L, Currency.EGP),
            appliedRate = rate
        )
        val accounts = mapOf(usdAcc.id to usdAcc, egpAcc.id to egpAcc)

        val expectedRateUi = TransferRateUiModel(
            fromCurrency = Currency.USD,
            toCurrency = Currency.EGP,
            toPerFrom = BigDecimal("50.00"),
            appliedAt = BASE_TIME
        )

        val outgoing = ((AccountLedgerMapper.map(
            account = usdAcc,
            transactions = listOf(transfer),
            openingBalance = null,
            accountsById = accounts,
            categoriesById = emptyMap()
        ).single() as AccountLedgerEntryUiModel.TransactionEntry).item) as TransactionHistoryItemUiModel.Transfer
        assertEquals(TransferAccountPerspective.OUTGOING, outgoing.accountPerspective)
        assertTrue(outgoing.isCrossCurrency)
        assertEquals("-100.00 USD", outgoing.primaryAmountDisplay)
        assertEquals("5,000.00 EGP", outgoing.secondaryAmountDisplay)
        assertEquals(expectedRateUi, outgoing.appliedRate)

        val incoming = ((AccountLedgerMapper.map(
            account = egpAcc,
            transactions = listOf(transfer),
            openingBalance = null,
            accountsById = accounts,
            categoriesById = emptyMap()
        ).single() as AccountLedgerEntryUiModel.TransactionEntry).item) as TransactionHistoryItemUiModel.Transfer
        assertEquals(TransferAccountPerspective.INCOMING, incoming.accountPerspective)
        assertTrue(incoming.isCrossCurrency)
        assertEquals("+5,000.00 EGP", incoming.primaryAmountDisplay)
        assertEquals("100.00 USD", incoming.secondaryAmountDisplay)
        assertEquals(expectedRateUi, incoming.appliedRate)
    }

    @Test
    fun sourceAccountIncludesLinkedFeeRowWhileDestinationRetainsLinkedFeeMetadataWithoutFeeRow() {
        val src = account(id = "src", name = "USD Cash", currency = Currency.USD)
        val dst = account(id = "dst", name = "EGP Bank", currency = Currency.EGP)
        val transferActive = sameCurrencyTransfer(
            id = "tr-active",
            sourceId = src.id,
            destinationId = dst.id,
            amount = Money(10_000L, Currency.USD),
            receivedAmount = Money(500_000L, Currency.EGP),
            occurredAt = BASE_TIME.plusSeconds(30)
        )
        val feeActive = expense(
            id = "fee-active",
            accountId = src.id,
            amount = Money(500L, Currency.USD),
            transferFeeForId = transferActive.id,
            occurredAt = BASE_TIME.plusSeconds(30)
        )
        val transferDirectVoidFee = sameCurrencyTransfer(
            id = "tr-direct-void-fee",
            sourceId = src.id,
            destinationId = dst.id,
            amount = Money(5_000L, Currency.USD),
            receivedAmount = Money(250_000L, Currency.EGP),
            occurredAt = BASE_TIME.plusSeconds(20)
        )
        val feeDirectVoid = expense(
            id = "fee-direct-void",
            accountId = src.id,
            amount = Money(200L, Currency.USD),
            transferFeeForId = transferDirectVoidFee.id,
            voidedAt = BASE_TIME.plusSeconds(25),
            occurredAt = BASE_TIME.plusSeconds(20)
        )
        val transferVoidedParent = sameCurrencyTransfer(
            id = "tr-void-parent",
            sourceId = src.id,
            destinationId = dst.id,
            amount = Money(8_000L, Currency.USD),
            receivedAmount = Money(400_000L, Currency.EGP),
            voidedAt = BASE_TIME.plusSeconds(15),
            occurredAt = BASE_TIME.plusSeconds(10)
        )
        val feeExcludedByParent = expense(
            id = "fee-parent-void",
            accountId = src.id,
            amount = Money(300L, Currency.USD),
            transferFeeForId = transferVoidedParent.id,
            occurredAt = BASE_TIME.plusSeconds(10)
        )

        val allTransactions = listOf(
            transferActive,
            feeActive,
            transferDirectVoidFee,
            feeDirectVoid,
            transferVoidedParent,
            feeExcludedByParent
        )
        val accounts = mapOf(src.id to src, dst.id to dst)

        val srcEntries = AccountLedgerMapper.map(
            account = src,
            transactions = allTransactions,
            openingBalance = null,
            accountsById = accounts,
            categoriesById = emptyMap()
        )
        val srcItems = srcEntries.map { (it as AccountLedgerEntryUiModel.TransactionEntry).item }
        assertEquals(
            listOf(
                "fee-active",
                "tr-active",
                "fee-direct-void",
                "tr-direct-void-fee",
                "fee-parent-void",
                "tr-void-parent"
            ),
            srcItems.map { it.id }
        )
        val srcFeeItem = srcItems.first { it.id == "fee-active" } as TransactionHistoryItemUiModel.Expense
        assertTrue(srcFeeItem.isTransferFee)
        assertEquals("tr-active", srcFeeItem.transferFeeForId)
        assertEquals("-5.00 USD", srcFeeItem.primaryAmountDisplay)
        val srcParentTransfer = srcItems.first { it.id == "tr-active" } as TransactionHistoryItemUiModel.Transfer
        assertEquals(
            LinkedTransferFeeUiModel(
                id = "fee-active",
                amount = MoneyUiModel(500L, Currency.USD),
                formattedAmount = "-5.00 USD",
                status = LinkedTransferFeeStatus.ACTIVE
            ),
            srcParentTransfer.linkedFee
        )

        val dstEntries = AccountLedgerMapper.map(
            account = dst,
            transactions = allTransactions,
            openingBalance = null,
            accountsById = accounts,
            categoriesById = emptyMap()
        )
        val dstItems = dstEntries
            .map { (it as AccountLedgerEntryUiModel.TransactionEntry).item as TransactionHistoryItemUiModel.Transfer }
            .associateBy { it.id }
        assertEquals(setOf("tr-active", "tr-direct-void-fee", "tr-void-parent"), dstItems.keys)
        assertFalse(dstItems.keys.any { it.startsWith("fee-") })
        assertEquals(LinkedTransferFeeStatus.ACTIVE, dstItems.getValue("tr-active").linkedFee?.status)
        assertEquals(
            LinkedTransferFeeStatus.DIRECTLY_VOIDED,
            dstItems.getValue("tr-direct-void-fee").linkedFee?.status
        )
        assertEquals(
            LinkedTransferFeeStatus.EXCLUDED_BY_VOIDED_PARENT,
            dstItems.getValue("tr-void-parent").linkedFee?.status
        )
    }

    @Test
    fun distinguishesDirectlyVoidedFeeFromFeeExcludedByVoidedParentTransfer() {
        val account = account(id = "src", name = "Cash")
        val voidedAt = BASE_TIME.plusSeconds(30)
        val directVoidFee = expense(
            id = "fee-direct",
            accountId = account.id,
            amount = Money(100L, Currency.EGP),
            transferFeeForId = "tr-active",
            voidedAt = voidedAt
        )
        val activeTransfer = sameCurrencyTransfer(
            id = "tr-active",
            sourceId = account.id,
            destinationId = "dst",
            amount = Money(10_000L, Currency.EGP)
        )
        val voidedTransfer = sameCurrencyTransfer(
            id = "tr-void",
            sourceId = account.id,
            destinationId = "dst",
            amount = Money(10_000L, Currency.EGP),
            voidedAt = voidedAt
        )
        val excludedFee = expense(
            id = "fee-excluded",
            accountId = account.id,
            amount = Money(400L, Currency.EGP),
            transferFeeForId = voidedTransfer.id,
            voidedAt = null
        )

        val byId = AccountLedgerMapper.map(
            account = account,
            transactions = listOf(activeTransfer, directVoidFee, voidedTransfer, excludedFee),
            openingBalance = null,
            accountsById = mapOf(account.id to account),
            categoriesById = emptyMap()
        ).associate { it.stableKey to it as AccountLedgerEntryUiModel.TransactionEntry }

        val direct = byId.getValue("tx_fee-direct").item
        assertTrue(direct.isVoided)
        assertFalse(direct.isExcludedByVoidedParentTransfer)
        assertTrue(direct.isExcludedFromCalculations)

        val excluded = byId.getValue("tx_fee-excluded").item
        assertFalse(excluded.isVoided)
        assertTrue(excluded.isExcludedByVoidedParentTransfer)
        assertTrue(excluded.isExcludedFromCalculations)

        val parentTransfer = byId.getValue("tx_tr-void").item as TransactionHistoryItemUiModel.Transfer
        assertEquals(LinkedTransferFeeStatus.EXCLUDED_BY_VOIDED_PARENT, parentTransfer.linkedFee?.status)
    }

    @Test
    fun sortsDeterministicallyByTimestampTransactionBeforeOpeningBalanceCreatedAtAndId() {
        val account = account(id = "acc-1", name = "Cash")
        val newerTx = income(
            id = "tx-newer",
            accountId = account.id,
            occurredAt = BASE_TIME.plusSeconds(120),
            createdAt = BASE_TIME.plusSeconds(120)
        )
        val sameTimeOlderCreatedB = expense(
            id = "exp-b",
            accountId = account.id,
            occurredAt = BASE_TIME,
            createdAt = BASE_TIME.plusSeconds(10)
        )
        val sameTimeOlderCreatedA = expense(
            id = "exp-a",
            accountId = account.id,
            occurredAt = BASE_TIME,
            createdAt = BASE_TIME.plusSeconds(10)
        )
        val sameTimeNewerCreated = income(
            id = "inc-z",
            accountId = account.id,
            occurredAt = BASE_TIME,
            createdAt = BASE_TIME.plusSeconds(20)
        )
        val sameTimeOpeningBalance = openingBalance(
            id = "ob-1",
            accountId = account.id,
            amount = Money(1_000L, Currency.EGP),
            effectiveAt = BASE_TIME,
            createdAt = BASE_TIME.plusSeconds(999)
        )

        val entries = AccountLedgerMapper.map(
            account = account,
            transactions = listOf(
                sameTimeOlderCreatedB,
                sameTimeNewerCreated,
                newerTx,
                sameTimeOlderCreatedA
            ),
            openingBalance = sameTimeOpeningBalance,
            accountsById = mapOf(account.id to account),
            categoriesById = emptyMap()
        )

        assertEquals(
            listOf("tx_tx-newer", "tx_inc-z", "tx_exp-a", "tx_exp-b", "ob_ob-1"),
            entries.map { it.stableKey }
        )
    }

    @Test
    fun groupsEntriesByLocalCalendarDateUsingZoneIdAndPreservesOrder() {
        val zone = ZoneId.of("Africa/Cairo") // UTC+2
        val account = account(id = "acc-1", name = "Cash")
        val lateLocalDay2 = income(
            id = "tx-d2-late",
            accountId = account.id,
            occurredAt = Instant.parse("2026-12-20T21:30:00Z") // 23:30 in Cairo on Dec 20
        )
        val crossesMidnightToDay2 = expense(
            id = "tx-d2-early",
            accountId = account.id,
            occurredAt = Instant.parse("2026-12-19T22:30:00Z") // 00:30 in Cairo on Dec 20
        )
        val day1Ob = openingBalance(
            id = "ob-d1",
            accountId = account.id,
            amount = Money(5_000L, Currency.EGP),
            effectiveAt = Instant.parse("2026-12-19T21:59:00Z") // 23:59 in Cairo on Dec 19
        )

        val mapped = AccountLedgerMapper.map(
            account = account,
            transactions = listOf(crossesMidnightToDay2, lateLocalDay2),
            openingBalance = day1Ob,
            accountsById = mapOf(account.id to account),
            categoriesById = emptyMap()
        )
        val groups = AccountLedgerMapper.groupByLocalDate(mapped, zone)

        assertEquals(2, groups.size)
        assertEquals(LocalDate.of(2026, 12, 20), groups[0].date)
        assertEquals(listOf("tx_tx-d2-late", "tx_tx-d2-early"), groups[0].entries.map { it.stableKey })
        assertEquals(LocalDate.of(2026, 12, 19), groups[1].date)
        assertEquals(listOf("ob_ob-d1"), groups[1].entries.map { it.stableKey })
        assertTrue(AccountLedgerMapper.groupByLocalDate(emptyList(), zone).isEmpty())
    }

    @Test
    fun typeFiltersIncludeOpeningBalanceOnlyForAllAndShowVoidedHidesDirectAndParentVoidedItems() {
        val account = account(id = "acc-1", name = "Cash")
        val ob = openingBalance(
            id = "ob-1",
            accountId = account.id,
            amount = Money(10_000L, Currency.EGP),
            effectiveAt = BASE_TIME.minusSeconds(10)
        )
        val incActive = income(id = "inc-active", accountId = account.id, occurredAt = BASE_TIME.plusSeconds(40))
        val expActive = expense(id = "exp-active", accountId = account.id, occurredAt = BASE_TIME.plusSeconds(30))
        val expVoided = expense(
            id = "exp-void",
            accountId = account.id,
            occurredAt = BASE_TIME.plusSeconds(25),
            voidedAt = BASE_TIME.plusSeconds(50)
        )
        val trVoided = sameCurrencyTransfer(
            id = "tr-void",
            sourceId = account.id,
            destinationId = "acc-2",
            amount = Money(2_000L, Currency.EGP),
            occurredAt = BASE_TIME.plusSeconds(20),
            voidedAt = BASE_TIME.plusSeconds(50)
        )
        val feeOfVoidedTransfer = expense(
            id = "fee-parent-void",
            accountId = account.id,
            amount = Money(200L, Currency.EGP),
            transferFeeForId = trVoided.id,
            occurredAt = BASE_TIME.plusSeconds(20)
        )
        val trActive = sameCurrencyTransfer(
            id = "tr-active",
            sourceId = account.id,
            destinationId = "acc-2",
            amount = Money(3_000L, Currency.EGP),
            occurredAt = BASE_TIME.plusSeconds(10)
        )
        val all = listOf(incActive, expActive, expVoided, trVoided, feeOfVoidedTransfer, trActive)

        val allShown = AccountLedgerMapper.map(
            account = account,
            transactions = all,
            openingBalance = ob,
            accountsById = mapOf(account.id to account),
            categoriesById = emptyMap(),
            filter = AccountLedgerFilter(type = TransactionHistoryTypeFilter.ALL, showVoided = true)
        )
        assertEquals(
            listOf(
                "tx_inc-active",
                "tx_exp-active",
                "tx_exp-void",
                "tx_fee-parent-void",
                "tx_tr-void",
                "tx_tr-active",
                "ob_ob-1"
            ),
            allShown.map { it.stableKey }
        )

        val allActiveOnly = AccountLedgerMapper.map(
            account = account,
            transactions = all,
            openingBalance = ob,
            accountsById = mapOf(account.id to account),
            categoriesById = emptyMap(),
            filter = AccountLedgerFilter(type = TransactionHistoryTypeFilter.ALL, showVoided = false)
        )
        assertEquals(
            listOf("tx_inc-active", "tx_exp-active", "tx_tr-active", "ob_ob-1"),
            allActiveOnly.map { it.stableKey }
        )

        val incomeOnly = AccountLedgerMapper.map(
            account = account,
            transactions = all,
            openingBalance = ob,
            accountsById = mapOf(account.id to account),
            categoriesById = emptyMap(),
            filter = AccountLedgerFilter(type = TransactionHistoryTypeFilter.INCOME, showVoided = true)
        )
        assertEquals(listOf("tx_inc-active"), incomeOnly.map { it.stableKey })

        val expensesOnlyNoVoid = AccountLedgerMapper.map(
            account = account,
            transactions = all,
            openingBalance = ob,
            accountsById = mapOf(account.id to account),
            categoriesById = emptyMap(),
            filter = AccountLedgerFilter(type = TransactionHistoryTypeFilter.EXPENSES, showVoided = false)
        )
        assertEquals(listOf("tx_exp-active"), expensesOnlyNoVoid.map { it.stableKey })

        val transfersOnlyNoVoid = AccountLedgerMapper.map(
            account = account,
            transactions = all,
            openingBalance = ob,
            accountsById = mapOf(account.id to account),
            categoriesById = emptyMap(),
            filter = AccountLedgerFilter(type = TransactionHistoryTypeFilter.TRANSFERS, showVoided = false)
        )
        assertEquals(listOf("tx_tr-active"), transfersOnlyNoVoid.map { it.stableKey })
    }

    @Test
    fun resolvesArchivedAndMissingCategoriesAndCounterpartyAccounts() {
        val archivedAt = BASE_TIME.plusSeconds(10)
        val primary = account(id = "acc-main", name = "Main", archivedAt = archivedAt)
        val archivedPeer = account(id = "acc-peer-old", name = "Old Peer", archivedAt = archivedAt)
        val archivedCat = category(id = "cat-old", name = "Legacy Dining", archivedAt = archivedAt)

        val expArchived = expense(
            id = "exp-arch",
            accountId = primary.id,
            categoryId = archivedCat.id,
            occurredAt = BASE_TIME.plusSeconds(30)
        )
        val expMissingCat = expense(
            id = "exp-missing-cat",
            accountId = primary.id,
            categoryId = "cat-deleted",
            occurredAt = BASE_TIME.plusSeconds(20)
        )
        val trArchivedPeer = sameCurrencyTransfer(
            id = "tr-arch-peer",
            sourceId = primary.id,
            destinationId = archivedPeer.id,
            amount = Money(1_000L, Currency.EGP),
            occurredAt = BASE_TIME.plusSeconds(15)
        )
        val trMissingPeer = sameCurrencyTransfer(
            id = "tr-missing-peer",
            sourceId = "acc-deleted",
            destinationId = primary.id,
            amount = Money(1_000L, Currency.EGP),
            occurredAt = BASE_TIME.plusSeconds(10)
        )

        val mapped = AccountLedgerMapper.map(
            account = primary,
            transactions = listOf(expArchived, expMissingCat, trArchivedPeer, trMissingPeer),
            openingBalance = null,
            accountsById = mapOf(primary.id to primary, archivedPeer.id to archivedPeer),
            categoriesById = mapOf(archivedCat.id to archivedCat),
            categoriesObserved = true
        ).associate { it.stableKey to (it as AccountLedgerEntryUiModel.TransactionEntry).item }

        val archivedItem = mapped.getValue("tx_exp-arch") as TransactionHistoryItemUiModel.Expense
        assertEquals(TransactionHistoryTitle.Resolved("Legacy Dining"), archivedItem.title)
        assertTrue(archivedItem.sourceAccount.isArchived)
        assertEquals(true, archivedItem.category?.isArchived)

        val missingCatItem = mapped.getValue("tx_exp-missing-cat") as TransactionHistoryItemUiModel.Expense
        assertEquals(TransactionHistoryTitle.UnavailableCategory, missingCatItem.title)
        assertEquals(true, missingCatItem.category?.isMissing)

        val archPeerItem = mapped.getValue("tx_tr-arch-peer") as TransactionHistoryItemUiModel.Transfer
        assertEquals("Old Peer", archPeerItem.destinationAccount.name)
        assertTrue(archPeerItem.destinationAccount.isArchived)

        val missingPeerItem = mapped.getValue("tx_tr-missing-peer") as TransactionHistoryItemUiModel.Transfer
        assertNull(missingPeerItem.sourceAccount.name)
        assertTrue(missingPeerItem.sourceAccount.isMissing)

        // When categories have not yet been observed, missing category falls back to ExpenseDefault.
        val beforeCategoriesObserved = AccountLedgerMapper.map(
            account = primary,
            transactions = listOf(expMissingCat),
            openingBalance = null,
            accountsById = mapOf(primary.id to primary),
            categoriesById = emptyMap(),
            categoriesObserved = false
        ).single() as AccountLedgerEntryUiModel.TransactionEntry
        assertEquals(TransactionHistoryTitle.ExpenseDefault, beforeCategoriesObserved.item.title)
    }

    @Test
    fun duplicateLinkedTransferFeesThrowInconsistentTransferFeeExceptionEvenWhenFilteredOut() {
        val account = account(id = "acc-1", name = "Cash")
        val otherTransfer = sameCurrencyTransfer(
            id = "tr-other-dup",
            sourceId = "acc-other",
            destinationId = "acc-third",
            amount = Money(10_000L, Currency.EGP),
            voidedAt = BASE_TIME.plusSeconds(10)
        )
        val fee1 = expense(
            id = "fee-1",
            accountId = "acc-other",
            amount = Money(100L, Currency.EGP),
            transferFeeForId = otherTransfer.id,
            voidedAt = BASE_TIME.plusSeconds(15)
        )
        val fee2 = expense(
            id = "fee-2",
            accountId = "acc-other",
            amount = Money(200L, Currency.EGP),
            transferFeeForId = otherTransfer.id
        )

        val failure = assertThrows(InconsistentTransferFeeException::class.java) {
            AccountLedgerMapper.map(
                account = account,
                transactions = listOf(otherTransfer, fee1, fee2),
                openingBalance = null,
                accountsById = mapOf(account.id to account),
                categoriesById = emptyMap(),
                filter = AccountLedgerFilter(
                    type = TransactionHistoryTypeFilter.INCOME,
                    showVoided = false
                )
            )
        }
        assertTrue(failure.message.orEmpty().contains("tr-other-dup"))
    }

    private fun account(
        id: String,
        name: String,
        currency: Currency = Currency.EGP,
        archivedAt: Instant? = null
    ) = Account(
        id = id,
        name = name,
        type = AccountType.CASH,
        currency = currency,
        createdAt = BASE_TIME,
        updatedAt = archivedAt ?: BASE_TIME,
        archivedAt = archivedAt
    )

    private fun category(
        id: String,
        name: String,
        type: CategoryType = CategoryType.EXPENSE,
        archivedAt: Instant? = null
    ) = Category(
        id = id,
        name = name,
        type = type,
        createdAt = BASE_TIME,
        updatedAt = archivedAt ?: BASE_TIME,
        archivedAt = archivedAt
    )

    private fun openingBalance(
        id: String,
        accountId: String,
        amount: Money,
        effectiveAt: Instant = BASE_TIME.minusSeconds(60),
        createdAt: Instant = BASE_TIME.minusSeconds(60)
    ) = OpeningBalance(
        id = id,
        accountId = accountId,
        amount = amount,
        effectiveAt = effectiveAt,
        createdAt = createdAt
    )

    private fun income(
        id: String,
        accountId: String,
        amount: Money = Money(10_000L, Currency.EGP),
        categoryId: String? = "cat-income",
        occurredAt: Instant = BASE_TIME,
        createdAt: Instant = occurredAt,
        voidedAt: Instant? = null
    ) = IncomeTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = createdAt,
        voidedAt = voidedAt,
        destinationAccountId = accountId,
        amount = amount,
        categoryId = categoryId,
        reportingRate = ReportingRateSnapshot(amount.currency, BigDecimal.ONE, occurredAt)
    )

    private fun expense(
        id: String,
        accountId: String,
        amount: Money = Money(2_500L, Currency.EGP),
        categoryId: String = "cat-expense",
        occurredAt: Instant = BASE_TIME,
        createdAt: Instant = occurredAt,
        voidedAt: Instant? = null,
        transferFeeForId: String? = null
    ) = ExpenseTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = createdAt,
        voidedAt = voidedAt,
        sourceAccountId = accountId,
        amount = amount,
        categoryId = categoryId,
        reportingRate = ReportingRateSnapshot(amount.currency, BigDecimal.ONE, occurredAt),
        transferFeeForId = transferFeeForId
    )

    private fun sameCurrencyTransfer(
        id: String,
        sourceId: String,
        destinationId: String,
        amount: Money,
        receivedAmount: Money = amount,
        occurredAt: Instant = BASE_TIME,
        createdAt: Instant = occurredAt,
        voidedAt: Instant? = null
    ) = TransferTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = createdAt,
        voidedAt = voidedAt,
        sourceAccountId = sourceId,
        destinationAccountId = destinationId,
        sentAmount = amount,
        receivedAmount = receivedAmount,
        appliedRate = if (amount.currency == receivedAmount.currency) {
            null
        } else {
            TransferRateSnapshot(amount.currency, receivedAmount.currency, BigDecimal("50.00"), occurredAt)
        }
    )

    private companion object {
        val BASE_TIME: Instant = Instant.parse("2026-12-20T10:00:00Z")
    }
}
