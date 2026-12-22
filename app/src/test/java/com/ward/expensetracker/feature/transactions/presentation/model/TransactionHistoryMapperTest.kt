package com.ward.expensetracker.feature.transactions.presentation.model

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import java.math.BigDecimal
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionHistoryMapperTest {
    @Test
    fun mapsIncomeWithCategoryAndPositiveSignPrefix() {
        val account = account(id = "acc-egp", name = "Cash", currency = Currency.EGP)
        val salary = category(id = "cat-salary", name = "Salary", type = CategoryType.INCOME)
        val tx = income(
            id = "inc-1",
            accountId = account.id,
            amount = Money(125_050L, Currency.EGP),
            categoryId = salary.id,
            note = "  Monthly pay  "
        )

        val result = TransactionHistoryMapper.map(
            transactions = listOf(tx),
            accountsById = mapOf(account.id to account),
            categoriesById = mapOf(salary.id to salary),
            perspectiveAccountId = account.id
        )

        val item = result.single() as TransactionHistoryItemUiModel.Income
        assertEquals(TransactionHistoryTitle.Resolved("Salary"), item.title)
        assertEquals("+1,250.50 EGP", item.primaryAmountDisplay)
        assertNull(item.secondaryAmountDisplay)
        assertEquals("Monthly pay", item.note)
        assertEquals(TransactionAccountRef("acc-egp", "Cash", isArchived = false), item.destinationAccount)
        assertEquals(
            TransactionCategoryRef("cat-salary", "Salary", isArchived = false, isMissing = false),
            item.category
        )
        assertEquals(
            TransactionAccountImpact(
                direction = AccountImpactDirection.INFLOW,
                amount = MoneyUiModel(125_050L, Currency.EGP),
                formattedDisplay = "+1,250.50 EGP"
            ),
            item.accountImpact
        )
        assertFalse(item.isVoided)
        assertFalse(item.isExcludedByVoidedParentTransfer)
        assertFalse(item.isExcludedFromCalculations)
    }

    @Test
    fun mapsIncomeWithoutCategoryUsingIncomeDefaultTitle() {
        val account = account(id = "acc-egp", name = "Wallet")
        val tx = income(id = "inc-no-cat", accountId = account.id, categoryId = null)

        val item = TransactionHistoryMapper.map(
            transactions = listOf(tx),
            accountsById = mapOf(account.id to account),
            categoriesById = emptyMap()
        ).single() as TransactionHistoryItemUiModel.Income

        assertEquals(TransactionHistoryTitle.IncomeDefault, item.title)
        assertNull(item.category)
        assertNull(item.accountImpact)
    }

    @Test
    fun mapsExpenseAndTransferFeeWithNegativeSignPrefix() {
        val account = account(id = "acc-egp", name = "Bank")
        val food = category(id = "cat-food", name = "Food", type = CategoryType.EXPENSE)
        val fees = category(id = "cat-fee", name = "Bank Fees", type = CategoryType.EXPENSE)
        val expenseTx = expense(
            id = "exp-1",
            accountId = account.id,
            amount = Money(7_525L, Currency.EGP),
            categoryId = food.id
        )
        val feeTx = expense(
            id = "fee-1",
            accountId = account.id,
            amount = Money(1_500L, Currency.EGP),
            categoryId = fees.id,
            transferFeeForId = "tr-1"
        )

        val result = TransactionHistoryMapper.map(
            transactions = listOf(expenseTx, feeTx),
            accountsById = mapOf(account.id to account),
            categoriesById = mapOf(food.id to food, fees.id to fees),
            perspectiveAccountId = account.id
        )

        val regular = result[0] as TransactionHistoryItemUiModel.Expense
        assertEquals(TransactionHistoryTitle.Resolved("Food"), regular.title)
        assertEquals("-75.25 EGP", regular.primaryAmountDisplay)
        assertFalse(regular.isTransferFee)
        assertEquals(AccountImpactDirection.OUTFLOW, regular.accountImpact?.direction)
        assertEquals("-75.25 EGP", regular.accountImpact?.formattedDisplay)

        val fee = result[1] as TransactionHistoryItemUiModel.Expense
        assertEquals(TransactionHistoryTitle.TransferFee, fee.title)
        assertEquals("-15.00 EGP", fee.primaryAmountDisplay)
        assertTrue(fee.isTransferFee)
        assertEquals("tr-1", fee.transferFeeForId)
        assertEquals("Bank Fees", fee.category?.name)
    }

    @Test
    fun resolvesArchivedAccountsAndCategories() {
        val archivedAt = BASE_TIME.plusSeconds(60)
        val archivedAccount = account(
            id = "acc-old",
            name = "Old Bank",
            updatedAt = archivedAt,
            archivedAt = archivedAt
        )
        val archivedCategory = category(
            id = "cat-old",
            name = "Legacy Travel",
            updatedAt = archivedAt,
            archivedAt = archivedAt
        )
        val tx = expense(
            id = "exp-old",
            accountId = archivedAccount.id,
            amount = Money(50_000L, Currency.EGP),
            categoryId = archivedCategory.id
        )

        val item = TransactionHistoryMapper.map(
            transactions = listOf(tx),
            accountsById = mapOf(archivedAccount.id to archivedAccount),
            categoriesById = mapOf(archivedCategory.id to archivedCategory)
        ).single() as TransactionHistoryItemUiModel.Expense

        assertEquals(TransactionHistoryTitle.Resolved("Legacy Travel"), item.title)
        assertTrue(item.sourceAccount.isArchived)
        assertEquals("Old Bank", item.sourceAccount.name)
        assertFalse(item.sourceAccount.isMissing)
        assertEquals(
            TransactionCategoryRef("cat-old", "Legacy Travel", isArchived = true, isMissing = false),
            item.category
        )
    }

    @Test
    fun fallsBackToUnavailableCategoryWhenReferencedCategoryIsMissingAfterObservation() {
        val tx = expense(
            id = "exp-missing",
            accountId = "missing-acc",
            amount = Money(2_000L, Currency.EGP),
            categoryId = "missing-cat"
        )

        val observedItem = TransactionHistoryMapper.map(
            transactions = listOf(tx),
            accountsById = emptyMap(),
            categoriesById = emptyMap(),
            categoriesObserved = true
        ).single() as TransactionHistoryItemUiModel.Expense

        assertEquals(TransactionHistoryTitle.UnavailableCategory, observedItem.title)
        assertEquals(
            TransactionCategoryRef(
                id = "missing-cat",
                name = TransactionHistoryMapper.UNAVAILABLE_CATEGORY_LABEL,
                isArchived = false,
                isMissing = true
            ),
            observedItem.category
        )
        assertEquals(TransactionAccountRef("missing-acc", null, isArchived = false), observedItem.sourceAccount)
        assertTrue(observedItem.sourceAccount.isMissing)

        val loadingItem = TransactionHistoryMapper.map(
            transactions = listOf(tx),
            accountsById = emptyMap(),
            categoriesById = emptyMap(),
            categoriesObserved = false
        ).single() as TransactionHistoryItemUiModel.Expense

        assertEquals(TransactionHistoryTitle.ExpenseDefault, loadingItem.title)
        assertNull(loadingItem.category)
    }

    @Test
    fun preservesCrossCurrencyTransferSentAndReceivedAmountsInGlobalHistory() {
        val usdAcc = account(id = "usd", name = "USD Cash", currency = Currency.USD)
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

        val globalItem = TransactionHistoryMapper.map(
            transactions = listOf(transfer),
            accountsById = mapOf(usdAcc.id to usdAcc, egpAcc.id to egpAcc),
            categoriesById = emptyMap()
        ).single() as TransactionHistoryItemUiModel.Transfer

        assertEquals(TransferAccountPerspective.GLOBAL, globalItem.accountPerspective)
        assertTrue(globalItem.isCrossCurrency)
        assertEquals("100.00 USD", globalItem.primaryAmountDisplay)
        assertEquals("5,000.00 EGP", globalItem.secondaryAmountDisplay)
        assertEquals("100.00 USD", globalItem.sentAmountDisplay)
        assertEquals("5,000.00 EGP", globalItem.receivedAmountDisplay)
        assertNull(globalItem.accountImpact)
        assertEquals(BigDecimal("50.00"), globalItem.appliedRate?.toPerFrom)
    }

    @Test
    fun mapsTransferImpactDifferentlyForSourceAndDestinationAccounts() {
        val usdAcc = account(id = "usd", name = "USD Cash", currency = Currency.USD)
        val egpAcc = account(id = "egp", name = "EGP Bank", currency = Currency.EGP)
        val transfer = TransferTransaction(
            id = "tr-fx",
            occurredAt = BASE_TIME,
            createdAt = BASE_TIME,
            sourceAccountId = usdAcc.id,
            destinationAccountId = egpAcc.id,
            sentAmount = Money(10_000L, Currency.USD),
            receivedAmount = Money(500_000L, Currency.EGP),
            appliedRate = TransferRateSnapshot(
                fromCurrency = Currency.USD,
                toCurrency = Currency.EGP,
                toPerFrom = BigDecimal("50.00"),
                appliedAt = BASE_TIME
            )
        )
        val accounts = mapOf(usdAcc.id to usdAcc, egpAcc.id to egpAcc)

        val sourceItem = TransactionHistoryMapper.map(
            transactions = listOf(transfer),
            accountsById = accounts,
            categoriesById = emptyMap(),
            filter = TransactionHistoryFilter(accountId = usdAcc.id),
            perspectiveAccountId = usdAcc.id
        ).single() as TransactionHistoryItemUiModel.Transfer

        assertEquals(TransferAccountPerspective.OUTGOING, sourceItem.accountPerspective)
        assertEquals("-100.00 USD", sourceItem.primaryAmountDisplay)
        assertEquals("5,000.00 EGP", sourceItem.secondaryAmountDisplay)
        assertEquals(
            TransactionAccountImpact(
                direction = AccountImpactDirection.OUTFLOW,
                amount = MoneyUiModel(10_000L, Currency.USD),
                formattedDisplay = "-100.00 USD"
            ),
            sourceItem.accountImpact
        )

        val destinationItem = TransactionHistoryMapper.map(
            transactions = listOf(transfer),
            accountsById = accounts,
            categoriesById = emptyMap(),
            filter = TransactionHistoryFilter(accountId = egpAcc.id),
            perspectiveAccountId = egpAcc.id
        ).single() as TransactionHistoryItemUiModel.Transfer

        assertEquals(TransferAccountPerspective.INCOMING, destinationItem.accountPerspective)
        assertEquals("+5,000.00 EGP", destinationItem.primaryAmountDisplay)
        assertEquals("100.00 USD", destinationItem.secondaryAmountDisplay)
        assertEquals(
            TransactionAccountImpact(
                direction = AccountImpactDirection.INFLOW,
                amount = MoneyUiModel(500_000L, Currency.EGP),
                formattedDisplay = "+5,000.00 EGP"
            ),
            destinationItem.accountImpact
        )
    }

    @Test
    fun distinguishesDirectlyVoidedTransactionFromActiveFeeOfVoidedTransfer() {
        val voidedAt = BASE_TIME.plusSeconds(30)
        val directVoid = expense(
            id = "exp-void",
            accountId = "a1",
            amount = Money(1_000L, Currency.EGP),
            categoryId = "cat-food",
            voidedAt = voidedAt
        )
        val voidedTransfer = sameCurrencyTransfer(
            id = "tr-void",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(10_000L, Currency.EGP),
            voidedAt = voidedAt
        )
        val linkedFee = expense(
            id = "fee-linked",
            accountId = "a1",
            amount = Money(500L, Currency.EGP),
            categoryId = "cat-fee",
            transferFeeForId = voidedTransfer.id,
            voidedAt = null
        )

        val items = TransactionHistoryMapper.map(
            transactions = listOf(directVoid, voidedTransfer, linkedFee),
            accountsById = emptyMap(),
            categoriesById = emptyMap()
        ).associateBy(TransactionHistoryItemUiModel::id)

        val directVoidItem = items.getValue("exp-void")
        assertTrue(directVoidItem.isVoided)
        assertEquals(voidedAt, directVoidItem.voidedAt)
        assertFalse(directVoidItem.isExcludedByVoidedParentTransfer)
        assertTrue(directVoidItem.isExcludedFromCalculations)

        val feeItem = items.getValue("fee-linked")
        assertFalse(feeItem.isVoided)
        assertNull(feeItem.voidedAt)
        assertTrue(feeItem.isExcludedByVoidedParentTransfer)
        assertTrue(feeItem.isExcludedFromCalculations)
    }

    @Test
    fun regression_expensesFilterStillFlagsFeeAsExcludedWhenVoidedParentTransferIsHidden() {
        val voidedTransfer = sameCurrencyTransfer(
            id = "tr-void",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(20_000L, Currency.EGP),
            voidedAt = BASE_TIME.plusSeconds(10)
        )
        val linkedFee = expense(
            id = "fee-of-void-transfer",
            accountId = "a1",
            amount = Money(500L, Currency.EGP),
            categoryId = "cat-fee",
            transferFeeForId = voidedTransfer.id,
            voidedAt = null
        )
        val activeExpense = expense(
            id = "exp-active",
            accountId = "a1",
            amount = Money(3_000L, Currency.EGP),
            categoryId = "cat-food"
        )
        val allTransactions = listOf(voidedTransfer, linkedFee, activeExpense)

        val shownExpenses = TransactionHistoryMapper.map(
            transactions = allTransactions,
            accountsById = emptyMap(),
            categoriesById = emptyMap(),
            filter = TransactionHistoryFilter(
                type = TransactionHistoryTypeFilter.EXPENSES,
                showVoided = true
            )
        )
        assertEquals(listOf("fee-of-void-transfer", "exp-active"), shownExpenses.map { it.id })
        val feeItem = shownExpenses.first() as TransactionHistoryItemUiModel.Expense
        assertFalse(feeItem.isVoided)
        assertTrue(feeItem.isExcludedByVoidedParentTransfer)
        assertTrue(feeItem.isExcludedFromCalculations)

        val activeOnlyExpenses = TransactionHistoryMapper.map(
            transactions = allTransactions,
            accountsById = emptyMap(),
            categoriesById = emptyMap(),
            filter = TransactionHistoryFilter(
                type = TransactionHistoryTypeFilter.EXPENSES,
                showVoided = false
            )
        )
        assertEquals(listOf("exp-active"), activeOnlyExpenses.map { it.id })
    }

    @Test
    fun appliesCombinedTypeAccountAndShowVoidedFiltersAndDefaultShowsVoided() {
        val incA1 = income(id = "inc-a1", accountId = "a1")
        val expA1 = expense(id = "exp-a1", accountId = "a1")
        val expA1Void = expense(id = "exp-a1-void", accountId = "a1", voidedAt = BASE_TIME.plusSeconds(5))
        val expA2 = expense(id = "exp-a2", accountId = "a2")
        val transferA1A2 = sameCurrencyTransfer(
            id = "tr-a1-a2",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(5_000L, Currency.EGP)
        )
        val transferA2A3 = sameCurrencyTransfer(
            id = "tr-a2-a3",
            sourceId = "a2",
            destinationId = "a3",
            amount = Money(5_000L, Currency.EGP)
        )
        val all = listOf(incA1, expA1, expA1Void, expA2, transferA1A2, transferA2A3)

        val defaultFilter = TransactionHistoryFilter()
        assertTrue(defaultFilter.showVoided)
        assertEquals(
            all.map { it.id },
            TransactionHistoryMapper.map(all, emptyMap(), emptyMap(), defaultFilter).map { it.id }
        )

        val expensesForA1NoVoid = TransactionHistoryMapper.map(
            all,
            emptyMap(),
            emptyMap(),
            TransactionHistoryFilter(
                type = TransactionHistoryTypeFilter.EXPENSES,
                accountId = "a1",
                showVoided = false
            )
        )
        assertEquals(listOf("exp-a1"), expensesForA1NoVoid.map { it.id })

        val transfersForA1 = TransactionHistoryMapper.map(
            all,
            emptyMap(),
            emptyMap(),
            TransactionHistoryFilter(
                type = TransactionHistoryTypeFilter.TRANSFERS,
                accountId = "a1",
                showVoided = true
            )
        )
        assertEquals(listOf("tr-a1-a2"), transfersForA1.map { it.id })

        val incomeForA2 = TransactionHistoryMapper.map(
            all,
            emptyMap(),
            emptyMap(),
            TransactionHistoryFilter(
                type = TransactionHistoryTypeFilter.INCOME,
                accountId = "a2",
                showVoided = true
            )
        )
        assertTrue(incomeForA2.isEmpty())
    }

    @Test
    fun returnsEmptyListForEmptyInputAndHandlesSameCurrencyTransfer() {
        assertTrue(
            TransactionHistoryMapper.map(
                transactions = emptyList(),
                accountsById = emptyMap(),
                categoriesById = emptyMap()
            ).isEmpty()
        )

        val transfer = sameCurrencyTransfer(
            id = "tr-same",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(10_000L, Currency.SAR)
        )
        val item = TransactionHistoryMapper.map(
            transactions = listOf(transfer),
            accountsById = emptyMap(),
            categoriesById = emptyMap()
        ).single() as TransactionHistoryItemUiModel.Transfer

        assertFalse(item.isCrossCurrency)
        assertEquals("100.00 SAR", item.primaryAmountDisplay)
        assertNull(item.secondaryAmountDisplay)
        assertEquals("100.00 SAR", item.sentAmountDisplay)
        assertEquals("100.00 SAR", item.receivedAmountDisplay)
        assertNull(item.appliedRate)
        assertNull(item.linkedFee)
    }

    @Test
    fun derivesAllFourLinkedTransferFeeStatesEvenWhenFilteredToTransfersOnly() {
        val activeTransfer = sameCurrencyTransfer(
            id = "tr-active-fee",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(10_000L, Currency.EGP)
        )
        val activeFee = expense(
            id = "fee-active",
            accountId = "a1",
            amount = Money(250L, Currency.EGP),
            transferFeeForId = activeTransfer.id
        )

        val transferWithVoidedFee = sameCurrencyTransfer(
            id = "tr-voided-fee",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(10_000L, Currency.EGP)
        )
        val directlyVoidedFee = expense(
            id = "fee-voided",
            accountId = "a1",
            amount = Money(300L, Currency.EGP),
            transferFeeForId = transferWithVoidedFee.id,
            voidedAt = BASE_TIME.plusSeconds(15)
        )

        val voidedTransfer = sameCurrencyTransfer(
            id = "tr-voided-parent",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(10_000L, Currency.EGP),
            voidedAt = BASE_TIME.plusSeconds(20)
        )
        val excludedFee = expense(
            id = "fee-excluded",
            accountId = "a1",
            amount = Money(400L, Currency.EGP),
            transferFeeForId = voidedTransfer.id,
            voidedAt = null
        )

        val transferNoFee = sameCurrencyTransfer(
            id = "tr-no-fee",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(10_000L, Currency.EGP)
        )

        val mappedTransfers = TransactionHistoryMapper.map(
            transactions = listOf(
                activeTransfer,
                activeFee,
                transferWithVoidedFee,
                directlyVoidedFee,
                voidedTransfer,
                excludedFee,
                transferNoFee
            ),
            accountsById = emptyMap(),
            categoriesById = emptyMap(),
            filter = TransactionHistoryFilter(
                type = TransactionHistoryTypeFilter.TRANSFERS,
                showVoided = true
            )
        ).associateBy { it.id }

        val activeItem = mappedTransfers.getValue("tr-active-fee") as TransactionHistoryItemUiModel.Transfer
        assertEquals(
            LinkedTransferFeeUiModel(
                id = "fee-active",
                amount = MoneyUiModel(250L, Currency.EGP),
                formattedAmount = "-2.50 EGP",
                status = LinkedTransferFeeStatus.ACTIVE
            ),
            activeItem.linkedFee
        )

        val voidedFeeItem = mappedTransfers.getValue("tr-voided-fee") as TransactionHistoryItemUiModel.Transfer
        assertEquals(
            LinkedTransferFeeUiModel(
                id = "fee-voided",
                amount = MoneyUiModel(300L, Currency.EGP),
                formattedAmount = "-3.00 EGP",
                status = LinkedTransferFeeStatus.DIRECTLY_VOIDED
            ),
            voidedFeeItem.linkedFee
        )

        val excludedFeeItem = mappedTransfers.getValue("tr-voided-parent") as TransactionHistoryItemUiModel.Transfer
        assertEquals(
            LinkedTransferFeeUiModel(
                id = "fee-excluded",
                amount = MoneyUiModel(400L, Currency.EGP),
                formattedAmount = "-4.00 EGP",
                status = LinkedTransferFeeStatus.EXCLUDED_BY_VOIDED_PARENT
            ),
            excludedFeeItem.linkedFee
        )

        val noFeeItem = mappedTransfers.getValue("tr-no-fee") as TransactionHistoryItemUiModel.Transfer
        assertNull(noFeeItem.linkedFee)
    }

    @Test
    fun groupsMappedTransactionsByLocalCalendarDatePreservingOrder() {
        val zone = java.time.ZoneId.of("UTC")
        val day2Late = income(id = "d2-late", accountId = "a1").copy(
            occurredAt = Instant.parse("2026-12-20T22:00:00Z")
        )
        val day2Early = expense(id = "d2-early", accountId = "a1").copy(
            occurredAt = Instant.parse("2026-12-20T05:00:00Z")
        )
        val day1 = income(id = "d1", accountId = "a1").copy(
            occurredAt = Instant.parse("2026-12-19T18:00:00Z")
        )

        val mapped = TransactionHistoryMapper.map(
            transactions = listOf(day2Late, day2Early, day1),
            accountsById = emptyMap(),
            categoriesById = emptyMap()
        )
        val groups = TransactionHistoryMapper.groupByLocalDate(mapped, zone)

        assertEquals(2, groups.size)
        assertEquals(java.time.LocalDate.of(2026, 12, 20), groups[0].date)
        assertEquals(listOf("d2-late", "d2-early"), groups[0].items.map { it.id })
        assertEquals(java.time.LocalDate.of(2026, 12, 19), groups[1].date)
        assertEquals(listOf("d1"), groups[1].items.map { it.id })
        assertTrue(TransactionHistoryMapper.groupByLocalDate(emptyList(), zone).isEmpty())
    }

    @Test
    fun oneValidLinkedFeeMapsNormally() {
        val transfer = sameCurrencyTransfer(
            id = "tr-1",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(10_000L, Currency.EGP)
        )
        val fee = expense(
            id = "fee-1",
            accountId = "a1",
            amount = Money(150L, Currency.EGP),
            transferFeeForId = transfer.id
        )

        val mapped = TransactionHistoryMapper.map(
            transactions = listOf(transfer, fee),
            accountsById = emptyMap(),
            categoriesById = emptyMap()
        ).associateBy(TransactionHistoryItemUiModel::id)

        val mappedTransfer = mapped.getValue("tr-1") as TransactionHistoryItemUiModel.Transfer
        assertEquals(
            LinkedTransferFeeUiModel(
                id = "fee-1",
                amount = MoneyUiModel(150L, Currency.EGP),
                formattedAmount = "-1.50 EGP",
                status = LinkedTransferFeeStatus.ACTIVE
            ),
            mappedTransfer.linkedFee
        )
    }

    @Test
    fun twoFeesReferencingSameTransferThrowInconsistentTransferFeeException() {
        val transfer = sameCurrencyTransfer(
            id = "tr-dup",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(10_000L, Currency.EGP)
        )
        val firstFee = expense(
            id = "fee-1",
            accountId = "a1",
            amount = Money(100L, Currency.EGP),
            transferFeeForId = transfer.id
        )
        val duplicateFee = expense(
            id = "fee-2",
            accountId = "a1",
            amount = Money(200L, Currency.EGP),
            transferFeeForId = transfer.id
        )

        val failure = assertThrows(InconsistentTransferFeeException::class.java) {
            TransactionHistoryMapper.map(
                transactions = listOf(transfer, firstFee, duplicateFee),
                accountsById = emptyMap(),
                categoriesById = emptyMap()
            )
        }
        assertTrue(failure.message.orEmpty().contains("tr-dup"))
    }

    @Test
    fun duplicateFeeDetectionIsIndependentOfUiFilters() {
        val voidedTransfer = sameCurrencyTransfer(
            id = "tr-filtered-dup",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(10_000L, Currency.EGP),
            voidedAt = BASE_TIME.plusSeconds(10)
        )
        val firstFee = expense(
            id = "fee-a",
            accountId = "a1",
            amount = Money(100L, Currency.EGP),
            transferFeeForId = voidedTransfer.id,
            voidedAt = BASE_TIME.plusSeconds(15)
        )
        val secondFee = expense(
            id = "fee-b",
            accountId = "a1",
            amount = Money(200L, Currency.EGP),
            transferFeeForId = voidedTransfer.id
        )

        val failure = assertThrows(InconsistentTransferFeeException::class.java) {
            TransactionHistoryMapper.map(
                transactions = listOf(voidedTransfer, firstFee, secondFee),
                accountsById = emptyMap(),
                categoriesById = emptyMap(),
                filter = TransactionHistoryFilter(
                    type = TransactionHistoryTypeFilter.INCOME,
                    accountId = "unrelated-account",
                    showVoided = false
                )
            )
        }
        assertTrue(failure.message.orEmpty().contains("tr-filtered-dup"))
    }

    @Test
    fun twoFeesReferencingDifferentTransfersRemainValid() {
        val transferOne = sameCurrencyTransfer(
            id = "tr-1",
            sourceId = "a1",
            destinationId = "a2",
            amount = Money(10_000L, Currency.EGP)
        )
        val feeOne = expense(
            id = "fee-1",
            accountId = "a1",
            amount = Money(100L, Currency.EGP),
            transferFeeForId = transferOne.id
        )
        val transferTwo = sameCurrencyTransfer(
            id = "tr-2",
            sourceId = "a1",
            destinationId = "a3",
            amount = Money(20_000L, Currency.EGP)
        )
        val feeTwo = expense(
            id = "fee-2",
            accountId = "a1",
            amount = Money(250L, Currency.EGP),
            transferFeeForId = transferTwo.id
        )

        val mapped = TransactionHistoryMapper.map(
            transactions = listOf(transferOne, feeOne, transferTwo, feeTwo),
            accountsById = emptyMap(),
            categoriesById = emptyMap()
        ).associateBy(TransactionHistoryItemUiModel::id)

        assertEquals("fee-1", (mapped.getValue("tr-1") as TransactionHistoryItemUiModel.Transfer).linkedFee?.id)
        assertEquals("fee-2", (mapped.getValue("tr-2") as TransactionHistoryItemUiModel.Transfer).linkedFee?.id)
    }

    private fun account(
        id: String,
        name: String,
        currency: Currency = Currency.EGP,
        updatedAt: Instant = BASE_TIME,
        archivedAt: Instant? = null
    ) = Account(
        id = id,
        name = name,
        type = AccountType.CASH,
        currency = currency,
        createdAt = BASE_TIME,
        updatedAt = updatedAt,
        archivedAt = archivedAt
    )

    private fun category(
        id: String,
        name: String,
        type: CategoryType = CategoryType.EXPENSE,
        updatedAt: Instant = BASE_TIME,
        archivedAt: Instant? = null
    ) = Category(
        id = id,
        name = name,
        type = type,
        createdAt = BASE_TIME,
        updatedAt = updatedAt,
        archivedAt = archivedAt
    )

    private fun income(
        id: String,
        accountId: String,
        amount: Money = Money(10_000L, Currency.EGP),
        categoryId: String? = "cat-income",
        note: String? = null,
        voidedAt: Instant? = null
    ) = IncomeTransaction(
        id = id,
        occurredAt = BASE_TIME,
        createdAt = BASE_TIME,
        note = note,
        voidedAt = voidedAt,
        destinationAccountId = accountId,
        amount = amount,
        categoryId = categoryId,
        reportingRate = ReportingRateSnapshot(amount.currency, BigDecimal.ONE, BASE_TIME)
    )

    private fun expense(
        id: String,
        accountId: String,
        amount: Money = Money(2_500L, Currency.EGP),
        categoryId: String = "cat-expense",
        note: String? = null,
        voidedAt: Instant? = null,
        transferFeeForId: String? = null
    ) = ExpenseTransaction(
        id = id,
        occurredAt = BASE_TIME,
        createdAt = BASE_TIME,
        note = note,
        voidedAt = voidedAt,
        sourceAccountId = accountId,
        amount = amount,
        categoryId = categoryId,
        reportingRate = ReportingRateSnapshot(amount.currency, BigDecimal.ONE, BASE_TIME),
        transferFeeForId = transferFeeForId
    )

    private fun sameCurrencyTransfer(
        id: String,
        sourceId: String,
        destinationId: String,
        amount: Money,
        voidedAt: Instant? = null
    ) = TransferTransaction(
        id = id,
        occurredAt = BASE_TIME,
        createdAt = BASE_TIME,
        voidedAt = voidedAt,
        sourceAccountId = sourceId,
        destinationAccountId = destinationId,
        sentAmount = amount,
        receivedAmount = amount,
        appliedRate = null
    )

    private companion object {
        val BASE_TIME: Instant = Instant.parse("2026-12-20T10:00:00Z")
    }
}
