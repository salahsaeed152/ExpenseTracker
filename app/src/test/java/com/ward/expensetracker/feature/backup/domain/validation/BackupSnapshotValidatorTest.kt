package com.ward.expensetracker.feature.backup.domain.validation

import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.feature.backup.domain.model.AccountBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportError
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupImportWarning
import com.ward.expensetracker.feature.backup.domain.model.BackupValidationErrorReason
import com.ward.expensetracker.feature.backup.domain.model.CategoryBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.InitializationMarkerBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.OpeningBalanceBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.ParsedBackup
import com.ward.expensetracker.feature.backup.domain.model.TransactionBackupRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSnapshotValidatorTest {

    private val validator = BackupSnapshotValidator(CalculateAccountBalancesUseCase())

    @Test
    fun acceptsValidHistoricalBackupWithArchivedRefsVoidedTransferFeeAndNegativeOpeningBalance() {
        val envelope = validHistoricalEnvelope()
        val result = validator.validate(ParsedBackup(envelope, hasUnknownKeys = false))

        assertTrue(result is BackupImportResult.Ready)
        val preview = (result as BackupImportResult.Ready).preview
        assertEquals(envelope, preview.envelope)
        assertTrue(preview.warnings.isEmpty())
        assertEquals(2, preview.recordCounts.accounts)
        assertEquals(2, preview.recordCounts.categories)
        assertEquals(2, preview.recordCounts.openingBalances)
        assertEquals(4, preview.recordCounts.transactions)
        assertEquals(2, preview.recordCounts.initializationMarkers)
    }

    @Test
    fun enforcesCompatibilityMetadataAndUnknownKeyPolicy() {
        val base = emptyEnvelope()

        assertError(
            BackupImportError.IncompatibleApplication,
            base.copy(applicationId = "com.other.app")
        )
        assertError(
            BackupImportError.UnsupportedBackupVersion,
            base.copy(backupFormatVersion = 0)
        )
        assertError(
            BackupImportError.UnsupportedBackupVersion,
            base.copy(minCompatibleBackupVersion = 0)
        )
        assertError(
            BackupImportError.UnsupportedBackupVersion,
            base.copy(backupFormatVersion = 1, minCompatibleBackupVersion = 2)
        )
        assertError(
            BackupImportError.UnsupportedBackupVersion,
            base.copy(backupFormatVersion = 2, minCompatibleBackupVersion = 2)
        )
        assertError(
            BackupImportError.UnsupportedDatabaseSchemaVersion,
            base.copy(databaseSchemaVersion = 4)
        )
        assertError(
            BackupImportError.UnsupportedDatabaseSchemaVersion,
            base.copy(databaseSchemaVersion = 6)
        )
        assertError(
            BackupImportError.ValidationFailed(BackupValidationErrorReason.INVALID_TIMESTAMP),
            base.copy(createdAtUtc = -1L)
        )

        // Format v1 rejects unknown keys
        assertError(
            BackupImportError.UnknownJsonKey,
            base,
            hasUnknownKeys = true
        )
        // Newer additive format with minCompatible <= 1 ignores unknown keys safely
        val additiveResult = validator.validate(
            ParsedBackup(
                envelope = base.copy(backupFormatVersion = 2, minCompatibleBackupVersion = 1),
                hasUnknownKeys = true
            )
        )
        assertTrue(additiveResult is BackupImportResult.Ready)
    }

    @Test
    fun exposesWarningForEmptyCategoriesWithoutStarterMarkerAndPreservesRecordsVerbatim() {
        val noMarker = emptyEnvelope(markers = emptyList())
        val warned = validator.validate(ParsedBackup(noMarker, hasUnknownKeys = false))
        assertTrue(warned is BackupImportResult.Ready)
        val preview = (warned as BackupImportResult.Ready).preview
        assertEquals(
            listOf(BackupImportWarning.EmptyCategoriesWithoutStarterMarker),
            preview.warnings
        )
        assertTrue(preview.envelope.data.categories.isEmpty())
        assertTrue(preview.envelope.data.initializationMarkers.isEmpty())

        val withMarker = emptyEnvelope(
            markers = listOf(
                InitializationMarkerBackupRecord(
                    BackupFormatConstants.STARTER_CATEGORIES_MARKER_KEY,
                    100L
                )
            )
        )
        val clean = validator.validate(ParsedBackup(withMarker, hasUnknownKeys = false))
        assertTrue((clean as BackupImportResult.Ready).preview.warnings.isEmpty())
    }

    @Test
    fun rejectsDuplicatePrimaryKeysAndUniquenessViolations() {
        val acc = account("a1")
        assertValidationReason(
            BackupValidationErrorReason.DUPLICATE_PRIMARY_KEY,
            emptyEnvelope(accounts = listOf(acc, acc))
        )
        val cat = category("c1", "EXPENSE")
        assertValidationReason(
            BackupValidationErrorReason.DUPLICATE_PRIMARY_KEY,
            emptyEnvelope(categories = listOf(cat, cat))
        )
        val ob = OpeningBalanceBackupRecord("ob1", "a1", 0L, "EGP", 10L, 10L)
        assertValidationReason(
            BackupValidationErrorReason.DUPLICATE_PRIMARY_KEY,
            emptyEnvelope(accounts = listOf(acc), openingBalances = listOf(ob, ob))
        )
        assertValidationReason(
            BackupValidationErrorReason.DUPLICATE_OPENING_BALANCE_ACCOUNT,
            emptyEnvelope(
                accounts = listOf(acc),
                openingBalances = listOf(ob, ob.copy(id = "ob2"))
            )
        )
        val tx = income("tx1", "a1")
        assertValidationReason(
            BackupValidationErrorReason.DUPLICATE_PRIMARY_KEY,
            emptyEnvelope(accounts = listOf(acc), transactions = listOf(tx, tx))
        )
        val marker = InitializationMarkerBackupRecord("k1", 10L)
        assertValidationReason(
            BackupValidationErrorReason.DUPLICATE_PRIMARY_KEY,
            emptyEnvelope(markers = listOf(marker, marker))
        )
    }

    @Test
    fun rejectsInvalidEnumsBlankValuesAndTimestampOrder() {
        assertValidationReason(
            BackupValidationErrorReason.BLANK_IDENTIFIER,
            emptyEnvelope(accounts = listOf(account("  ")))
        )
        assertValidationReason(
            BackupValidationErrorReason.BLANK_NAME,
            emptyEnvelope(accounts = listOf(account("a1").copy(name = " ")))
        )
        assertValidationReason(
            BackupValidationErrorReason.INVALID_ENUM_VALUE,
            emptyEnvelope(accounts = listOf(account("a1").copy(accountType = "CRYPTO")))
        )
        assertValidationReason(
            BackupValidationErrorReason.INVALID_ENUM_VALUE,
            emptyEnvelope(accounts = listOf(account("a1").copy(currencyCode = "EUR")))
        )
        assertValidationReason(
            BackupValidationErrorReason.INVALID_TIMESTAMP_ORDER,
            emptyEnvelope(accounts = listOf(account("a1").copy(createdAtUtc = 50L, updatedAtUtc = 40L)))
        )
        assertValidationReason(
            BackupValidationErrorReason.INVALID_TIMESTAMP_ORDER,
            emptyEnvelope(
                accounts = listOf(
                    account("a1").copy(createdAtUtc = 10L, updatedAtUtc = 50L, archivedAtUtc = 40L)
                )
            )
        )
        assertValidationReason(
            BackupValidationErrorReason.INVALID_TIMESTAMP_ORDER,
            emptyEnvelope(
                accounts = listOf(account("a1")),
                transactions = listOf(income("t1", "a1").copy(createdAtUtc = 100L, voidedAtUtc = 99L))
            )
        )
    }

    @Test
    fun rejectsMissingCategoryWrongCategoryTypeAndMissingAccountReferences() {
        val acc = account("a1")
        val incCat = category("ci", "INCOME")
        val expCat = category("ce", "EXPENSE")

        assertValidationReason(
            BackupValidationErrorReason.MISSING_ACCOUNT_REFERENCE,
            emptyEnvelope(openingBalances = listOf(OpeningBalanceBackupRecord("ob1", "missing", 10L, "EGP", 1L, 1L)))
        )
        assertValidationReason(
            BackupValidationErrorReason.MISSING_CATEGORY_REFERENCE,
            emptyEnvelope(
                accounts = listOf(acc),
                transactions = listOf(expense("e1", "a1", "missing"))
            )
        )
        assertValidationReason(
            BackupValidationErrorReason.CATEGORY_TYPE_MISMATCH,
            emptyEnvelope(
                accounts = listOf(acc),
                categories = listOf(incCat),
                transactions = listOf(expense("e1", "a1", "ci"))
            )
        )
        assertValidationReason(
            BackupValidationErrorReason.CATEGORY_TYPE_MISMATCH,
            emptyEnvelope(
                accounts = listOf(acc),
                categories = listOf(expCat),
                transactions = listOf(income("i1", "a1", categoryId = "ce"))
            )
        )
    }

    @Test
    fun validatesSubtypeColumnsDecimalsAndTransferRatesStrictly() {
        val egp = account("egp", "EGP")
        val usd = account("usd", "USD")
        val expCat = category("ce", "EXPENSE")

        assertValidationReason(
            BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS,
            emptyEnvelope(
                accounts = listOf(egp),
                transactions = listOf(income("i1", "egp").copy(sourceAccountId = "egp"))
            )
        )
        assertValidationReason(
            BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS,
            emptyEnvelope(
                accounts = listOf(egp, usd),
                transactions = listOf(
                    transfer("tr1", "egp", "usd", 100L, 2L, "0.02")
                        .copy(transferRateAppliedAtUtc = null)
                )
            )
        )
        // Non-canonical decimal ("1.00")
        assertValidationReason(
            BackupValidationErrorReason.INVALID_DECIMAL_FORMAT,
            emptyEnvelope(
                accounts = listOf(egp),
                categories = listOf(expCat),
                transactions = listOf(expense("e1", "egp", "ce").copy(reportingEgpPerUnit = "1.00"))
            )
        )
        // Scientific notation DoS string
        assertValidationReason(
            BackupValidationErrorReason.INVALID_DECIMAL_FORMAT,
            emptyEnvelope(
                accounts = listOf(usd),
                categories = listOf(expCat),
                transactions = listOf(
                    expense("e1", "usd", "ce", currency = "USD", rate = "1e999999999")
                )
            )
        )
        // Scale > 8
        assertValidationReason(
            BackupValidationErrorReason.INVALID_EXCHANGE_RATE,
            emptyEnvelope(
                accounts = listOf(usd),
                categories = listOf(expCat),
                transactions = listOf(
                    expense("e1", "usd", "ce", currency = "USD", rate = "1.123456789")
                )
            )
        )
        // EGP reporting rate != 1
        assertValidationReason(
            BackupValidationErrorReason.INVALID_EXCHANGE_RATE,
            emptyEnvelope(
                accounts = listOf(egp),
                categories = listOf(expCat),
                transactions = listOf(expense("e1", "egp", "ce", rate = "2"))
            )
        )
        // Same-currency transfer with rate or mismatched amounts
        assertValidationReason(
            BackupValidationErrorReason.INVALID_AMOUNT,
            emptyEnvelope(
                accounts = listOf(egp, account("egp2", "EGP")),
                transactions = listOf(
                    transfer("tr1", "egp", "egp2", 100L, 99L, rate = null, toCurrency = "EGP")
                )
            )
        )
        assertValidationReason(
            BackupValidationErrorReason.INVALID_EXCHANGE_RATE,
            emptyEnvelope(
                accounts = listOf(egp, account("egp2", "EGP")),
                transactions = listOf(
                    transfer("tr1", "egp", "egp2", 100L, 100L, rate = "1", toCurrency = "EGP")
                )
            )
        )
    }

    @Test
    fun validatesTransferFeeRelationshipsOrderIndependentlyAndDetectsOverflow() {
        val egp = account("egp", "EGP")
        val egp2 = account("egp2", "EGP")
        val usd = account("usd", "USD")
        val expCat = category("ce", "EXPENSE")
        val parent = transfer("tr1", "egp", "usd", 1_000L, 20L, "0.02")

        // Fee BEFORE parent is valid
        val orderedOk = validator.validate(
            ParsedBackup(
                emptyEnvelope(
                    accounts = listOf(egp, usd),
                    categories = listOf(expCat),
                    transactions = listOf(
                        expense("fee1", "egp", "ce", transferFeeForId = "tr1"),
                        parent
                    )
                ),
                hasUnknownKeys = false
            )
        )
        assertTrue(orderedOk is BackupImportResult.Ready)

        // Missing parent
        assertValidationReason(
            BackupValidationErrorReason.MISSING_TRANSFER_FEE_PARENT,
            emptyEnvelope(
                accounts = listOf(egp),
                categories = listOf(expCat),
                transactions = listOf(expense("fee1", "egp", "ce", transferFeeForId = "missing"))
            )
        )
        // Duplicate fee referencing same parent
        assertValidationReason(
            BackupValidationErrorReason.DUPLICATE_TRANSFER_FEE_PARENT,
            emptyEnvelope(
                accounts = listOf(egp, usd),
                categories = listOf(expCat),
                transactions = listOf(
                    parent,
                    expense("fee1", "egp", "ce", transferFeeForId = "tr1"),
                    expense("fee2", "egp", "ce", transferFeeForId = "tr1")
                )
            )
        )
        // Source account mismatch
        assertValidationReason(
            BackupValidationErrorReason.INVALID_TRANSFER_FEE_PARENT,
            emptyEnvelope(
                accounts = listOf(egp, egp2, usd),
                categories = listOf(expCat),
                transactions = listOf(
                    parent,
                    expense("fee1", "egp2", "ce", transferFeeForId = "tr1")
                )
            )
        )
        // Currency mismatch
        assertValidationReason(
            BackupValidationErrorReason.CURRENCY_MISMATCH,
            emptyEnvelope(
                accounts = listOf(egp, usd),
                categories = listOf(expCat),
                transactions = listOf(
                    parent,
                    expense("fee1", "egp", "ce", currency = "USD", rate = "50", transferFeeForId = "tr1")
                )
            )
        )
        // Overflow in balance sum
        assertValidationReason(
            BackupValidationErrorReason.ARITHMETIC_OVERFLOW,
            emptyEnvelope(
                accounts = listOf(egp),
                transactions = listOf(
                    income("i1", "egp", amount = Long.MAX_VALUE),
                    income("i2", "egp", amount = 1L)
                )
            )
        )
    }

    private fun assertError(
        expected: BackupImportError,
        envelope: BackupEnvelope,
        hasUnknownKeys: Boolean = false
    ) {
        val result = validator.validate(ParsedBackup(envelope, hasUnknownKeys))
        assertEquals(BackupImportResult.Failure(expected), result)
    }

    private fun assertValidationReason(
        expected: BackupValidationErrorReason,
        envelope: BackupEnvelope
    ) {
        assertError(BackupImportError.ValidationFailed(expected), envelope)
    }

    private fun validHistoricalEnvelope(): BackupEnvelope = emptyEnvelope(
        accounts = listOf(
            account("egp", "EGP").copy(archivedAtUtc = 9_000L, updatedAtUtc = 9_000L),
            account("usd", "USD")
        ),
        categories = listOf(
            category("ce", "EXPENSE").copy(archivedAtUtc = 8_000L, updatedAtUtc = 8_000L),
            category("ci", "INCOME")
        ),
        openingBalances = listOf(
            OpeningBalanceBackupRecord("ob1", "egp", -500L, "EGP", 10L, 20L),
            OpeningBalanceBackupRecord("ob2", "usd", 0L, "USD", 10L, 20L)
        ),
        transactions = listOf(
            income("i1", "egp", categoryId = null),
            transfer("tr1", "egp", "usd", 1_000L, 20L, "0.02").copy(voidedAtUtc = 7_000L),
            expense("fee1", "egp", "ce", transferFeeForId = "tr1"), // active fee on voided transfer
            income("i2", "egp", categoryId = "ci").copy(occurredAtUtc = 500L, createdAtUtc = 1_000L)
        ),
        markers = listOf(
            InitializationMarkerBackupRecord(BackupFormatConstants.STARTER_CATEGORIES_MARKER_KEY, 1L),
            InitializationMarkerBackupRecord("future_marker_key", 2L)
        )
    )

    private fun emptyEnvelope(
        accounts: List<AccountBackupRecord> = emptyList(),
        categories: List<CategoryBackupRecord> = emptyList(),
        openingBalances: List<OpeningBalanceBackupRecord> = emptyList(),
        transactions: List<TransactionBackupRecord> = emptyList(),
        markers: List<InitializationMarkerBackupRecord> = listOf(
            InitializationMarkerBackupRecord(BackupFormatConstants.STARTER_CATEGORIES_MARKER_KEY, 1L)
        )
    ): BackupEnvelope = BackupEnvelope(
        applicationId = BackupFormatConstants.APPLICATION_ID,
        backupFormatVersion = 1,
        minCompatibleBackupVersion = 1,
        databaseSchemaVersion = 5,
        createdAtUtc = 1_000L,
        data = BackupDataSnapshot(accounts, categories, openingBalances, transactions, markers)
    )

    private fun account(id: String, currency: String = "EGP") = AccountBackupRecord(
        id = id,
        name = "Account $id",
        accountType = "CASH",
        currencyCode = currency,
        createdAtUtc = 100L,
        updatedAtUtc = 100L,
        archivedAtUtc = null
    )

    private fun category(id: String, type: String) = CategoryBackupRecord(
        id = id,
        name = "Category $id",
        categoryType = type,
        createdAtUtc = 100L,
        updatedAtUtc = 100L,
        archivedAtUtc = null
    )

    private fun income(
        id: String,
        destinationAccountId: String,
        amount: Long = 100L,
        categoryId: String? = null
    ) = TransactionBackupRecord(
        id = id,
        transactionType = "INCOME",
        occurredAtUtc = 1_000L,
        createdAtUtc = 1_000L,
        note = null,
        voidedAtUtc = null,
        sourceAccountId = null,
        destinationAccountId = destinationAccountId,
        amountMinorUnits = amount,
        amountCurrencyCode = "EGP",
        categoryId = categoryId,
        reportingCurrencyCode = "EGP",
        reportingEgpPerUnit = "1",
        reportingRecordedAtUtc = 1_000L,
        sentAmountMinorUnits = null,
        sentCurrencyCode = null,
        receivedAmountMinorUnits = null,
        receivedCurrencyCode = null,
        transferRateFromCurrencyCode = null,
        transferRateToCurrencyCode = null,
        transferRateToPerFrom = null,
        transferRateAppliedAtUtc = null,
        transferFeeForId = null
    )

    private fun expense(
        id: String,
        sourceAccountId: String,
        categoryId: String,
        currency: String = "EGP",
        rate: String = "1",
        transferFeeForId: String? = null
    ) = TransactionBackupRecord(
        id = id,
        transactionType = "EXPENSE",
        occurredAtUtc = 1_000L,
        createdAtUtc = 1_000L,
        note = null,
        voidedAtUtc = null,
        sourceAccountId = sourceAccountId,
        destinationAccountId = null,
        amountMinorUnits = 50L,
        amountCurrencyCode = currency,
        categoryId = categoryId,
        reportingCurrencyCode = currency,
        reportingEgpPerUnit = rate,
        reportingRecordedAtUtc = 1_000L,
        sentAmountMinorUnits = null,
        sentCurrencyCode = null,
        receivedAmountMinorUnits = null,
        receivedCurrencyCode = null,
        transferRateFromCurrencyCode = null,
        transferRateToCurrencyCode = null,
        transferRateToPerFrom = null,
        transferRateAppliedAtUtc = null,
        transferFeeForId = transferFeeForId
    )

    private fun transfer(
        id: String,
        sourceAccountId: String,
        destinationAccountId: String,
        sent: Long,
        received: Long,
        rate: String?,
        toCurrency: String = "USD"
    ) = TransactionBackupRecord(
        id = id,
        transactionType = "TRANSFER",
        occurredAtUtc = 1_000L,
        createdAtUtc = 1_000L,
        note = null,
        voidedAtUtc = null,
        sourceAccountId = sourceAccountId,
        destinationAccountId = destinationAccountId,
        amountMinorUnits = null,
        amountCurrencyCode = null,
        categoryId = null,
        reportingCurrencyCode = null,
        reportingEgpPerUnit = null,
        reportingRecordedAtUtc = null,
        sentAmountMinorUnits = sent,
        sentCurrencyCode = "EGP",
        receivedAmountMinorUnits = received,
        receivedCurrencyCode = toCurrency,
        transferRateFromCurrencyCode = rate?.let { "EGP" },
        transferRateToCurrencyCode = rate?.let { toCurrency },
        transferRateToPerFrom = rate,
        transferRateAppliedAtUtc = rate?.let { 1_000L },
        transferFeeForId = null
    )
}
