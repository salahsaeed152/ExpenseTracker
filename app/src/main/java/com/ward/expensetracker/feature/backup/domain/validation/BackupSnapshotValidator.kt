package com.ward.expensetracker.feature.backup.domain.validation

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.domain.usecase.LedgerCalculationSupport
import com.ward.expensetracker.feature.backup.domain.model.AccountBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportError
import com.ward.expensetracker.feature.backup.domain.model.BackupImportPreview
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupImportWarning
import com.ward.expensetracker.feature.backup.domain.model.BackupValidationErrorReason
import com.ward.expensetracker.feature.backup.domain.model.CategoryBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.OpeningBalanceBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.ParsedBackup
import com.ward.expensetracker.feature.backup.domain.model.TransactionBackupRecord
import java.math.BigDecimal
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure domain validator for parsed backup envelopes.
 *
 * Enforces compatibility metadata, unknown-key policy (after envelope parsing, independent of JSON
 * property ordering), structural subtype nullability, canonical decimal strings, relational
 * integrity, and historical-safe financial invariants without applying creation-time restrictions
 * that reject archived accounts/categories or fees linked to voided transfers.
 */
@Singleton
class BackupSnapshotValidator @Inject constructor(
    private val calculateAccountBalancesUseCase: CalculateAccountBalancesUseCase
) {
    fun validate(parsed: ParsedBackup): BackupImportResult {
        val envelope = parsed.envelope
        validateEnvelopeMetadata(envelope, parsed.hasUnknownKeys)?.let { error ->
            return BackupImportResult.Failure(error)
        }

        val data = envelope.data
        val accountsById = LinkedHashMap<String, Account>(data.accounts.size)
        for (record in data.accounts) {
            val account = validateAccount(record, accountsById).getOrElse { return it }
            accountsById[account.id] = account
        }

        val categoriesById = LinkedHashMap<String, Category>(data.categories.size)
        for (record in data.categories) {
            val category = validateCategory(record, categoriesById).getOrElse { return it }
            categoriesById[category.id] = category
        }

        val openingBalances = ArrayList<OpeningBalance>(data.openingBalances.size)
        val openingBalanceIds = HashSet<String>(data.openingBalances.size)
        val openingBalanceAccounts = HashSet<String>(data.openingBalances.size)
        for (record in data.openingBalances) {
            val openingBalance = validateOpeningBalance(
                record = record,
                seenIds = openingBalanceIds,
                seenAccountIds = openingBalanceAccounts,
                accountsById = accountsById
            ).getOrElse { return it }
            openingBalances.add(openingBalance)
        }

        val transactions = ArrayList<Transaction>(data.transactions.size)
        val transactionsById = LinkedHashMap<String, Transaction>(data.transactions.size)
        for (record in data.transactions) {
            val transaction = validateTransaction(
                record = record,
                seenTransactions = transactionsById,
                accountsById = accountsById,
                categoriesById = categoriesById
            ).getOrElse { return it }
            transactions.add(transaction)
            transactionsById[transaction.id] = transaction
        }

        validateTransferFeeRelationships(transactions, transactionsById)?.let { error ->
            return BackupImportResult.Failure(error)
        }

        val markerKeys = HashSet<String>(data.initializationMarkers.size)
        for (marker in data.initializationMarkers) {
            if (marker.key.isBlank()) {
                return failure(BackupValidationErrorReason.BLANK_IDENTIFIER)
            }
            if (!markerKeys.add(marker.key)) {
                return failure(BackupValidationErrorReason.DUPLICATE_PRIMARY_KEY)
            }
        }

        validateExactArithmetic(
            accounts = accountsById.values.toList(),
            openingBalances = openingBalances,
            transactions = transactions
        )?.let { error -> return BackupImportResult.Failure(error) }

        val warnings = buildWarnings(data.categories.isEmpty(), markerKeys)
        return BackupImportResult.Ready(
            BackupImportPreview(
                applicationId = envelope.applicationId,
                backupFormatVersion = envelope.backupFormatVersion,
                minCompatibleBackupVersion = envelope.minCompatibleBackupVersion,
                databaseSchemaVersion = envelope.databaseSchemaVersion,
                createdAtUtc = envelope.createdAtUtc,
                recordCounts = data.recordCounts(),
                warnings = warnings,
                envelope = envelope
            )
        )
    }

    private fun validateEnvelopeMetadata(
        envelope: BackupEnvelope,
        hasUnknownKeys: Boolean
    ): BackupImportError? {
        if (envelope.applicationId != BackupFormatConstants.APPLICATION_ID) {
            return BackupImportError.IncompatibleApplication
        }
        val formatVersion = envelope.backupFormatVersion
        val minCompatible = envelope.minCompatibleBackupVersion
        if (formatVersion < 1 ||
            minCompatible < 1 ||
            minCompatible > formatVersion ||
            minCompatible > BackupFormatConstants.FORMAT_VERSION
        ) {
            return BackupImportError.UnsupportedBackupVersion
        }
        if (hasUnknownKeys && formatVersion == BackupFormatConstants.FORMAT_VERSION) {
            return BackupImportError.UnknownJsonKey
        }
        if (envelope.databaseSchemaVersion != BackupFormatConstants.SUPPORTED_DATABASE_SCHEMA_VERSION) {
            return BackupImportError.UnsupportedDatabaseSchemaVersion
        }
        if (envelope.createdAtUtc < 0L) {
            return BackupImportError.ValidationFailed(BackupValidationErrorReason.INVALID_TIMESTAMP)
        }
        return null
    }

    private fun validateAccount(
        record: AccountBackupRecord,
        seen: Map<String, Account>
    ): Outcome<Account> {
        if (record.id.isBlank()) return fail(BackupValidationErrorReason.BLANK_IDENTIFIER)
        if (record.id in seen) return fail(BackupValidationErrorReason.DUPLICATE_PRIMARY_KEY)
        if (record.name.isBlank()) return fail(BackupValidationErrorReason.BLANK_NAME)
        val type = parseAccountType(record.accountType)
            ?: return fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        val currency = parseCurrency(record.currencyCode)
            ?: return fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        if (record.updatedAtUtc < record.createdAtUtc) {
            return fail(BackupValidationErrorReason.INVALID_TIMESTAMP_ORDER)
        }
        val archivedAt = record.archivedAtUtc
        if (archivedAt != null &&
            (archivedAt < record.createdAtUtc || archivedAt < record.updatedAtUtc)
        ) {
            return fail(BackupValidationErrorReason.INVALID_TIMESTAMP_ORDER)
        }
        return Outcome.Ok(
            Account(
                id = record.id,
                name = record.name,
                type = type,
                currency = currency,
                createdAt = Instant.ofEpochMilli(record.createdAtUtc),
                updatedAt = Instant.ofEpochMilli(record.updatedAtUtc),
                archivedAt = archivedAt?.let(Instant::ofEpochMilli)
            )
        )
    }

    private fun validateCategory(
        record: CategoryBackupRecord,
        seen: Map<String, Category>
    ): Outcome<Category> {
        if (record.id.isBlank()) return fail(BackupValidationErrorReason.BLANK_IDENTIFIER)
        if (record.id in seen) return fail(BackupValidationErrorReason.DUPLICATE_PRIMARY_KEY)
        if (record.name.isBlank()) return fail(BackupValidationErrorReason.BLANK_NAME)
        val type = parseCategoryType(record.categoryType)
            ?: return fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        if (record.updatedAtUtc < record.createdAtUtc) {
            return fail(BackupValidationErrorReason.INVALID_TIMESTAMP_ORDER)
        }
        val archivedAt = record.archivedAtUtc
        if (archivedAt != null &&
            (archivedAt < record.createdAtUtc || archivedAt < record.updatedAtUtc)
        ) {
            return fail(BackupValidationErrorReason.INVALID_TIMESTAMP_ORDER)
        }
        return Outcome.Ok(
            Category(
                id = record.id,
                name = record.name,
                type = type,
                createdAt = Instant.ofEpochMilli(record.createdAtUtc),
                updatedAt = Instant.ofEpochMilli(record.updatedAtUtc),
                archivedAt = archivedAt?.let(Instant::ofEpochMilli)
            )
        )
    }

    private fun validateOpeningBalance(
        record: OpeningBalanceBackupRecord,
        seenIds: MutableSet<String>,
        seenAccountIds: MutableSet<String>,
        accountsById: Map<String, Account>
    ): Outcome<OpeningBalance> {
        if (record.id.isBlank() || record.accountId.isBlank()) {
            return fail(BackupValidationErrorReason.BLANK_IDENTIFIER)
        }
        if (!seenIds.add(record.id)) return fail(BackupValidationErrorReason.DUPLICATE_PRIMARY_KEY)
        if (!seenAccountIds.add(record.accountId)) {
            return fail(BackupValidationErrorReason.DUPLICATE_OPENING_BALANCE_ACCOUNT)
        }
        val currency = parseCurrency(record.amountCurrencyCode)
            ?: return fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        // Archived accounts remain valid for historical opening balances.
        val account = accountsById[record.accountId]
            ?: return fail(BackupValidationErrorReason.MISSING_ACCOUNT_REFERENCE)
        if (account.currency != currency) {
            return fail(BackupValidationErrorReason.CURRENCY_MISMATCH)
        }
        // Negative and zero opening balances are valid domain values.
        return Outcome.Ok(
            OpeningBalance(
                id = record.id,
                accountId = record.accountId,
                amount = Money(record.amountMinorUnits, currency),
                effectiveAt = Instant.ofEpochMilli(record.effectiveAtUtc),
                createdAt = Instant.ofEpochMilli(record.createdAtUtc)
            )
        )
    }

    private fun validateTransaction(
        record: TransactionBackupRecord,
        seenTransactions: Map<String, Transaction>,
        accountsById: Map<String, Account>,
        categoriesById: Map<String, Category>
    ): Outcome<Transaction> {
        if (record.id.isBlank()) return fail(BackupValidationErrorReason.BLANK_IDENTIFIER)
        if (record.id in seenTransactions) {
            return fail(BackupValidationErrorReason.DUPLICATE_PRIMARY_KEY)
        }
        if (record.voidedAtUtc != null && record.voidedAtUtc < record.createdAtUtc) {
            return fail(BackupValidationErrorReason.INVALID_TIMESTAMP_ORDER)
        }
        return when (record.transactionType) {
            TYPE_INCOME -> validateIncome(record, accountsById, categoriesById)
            TYPE_EXPENSE -> validateExpense(record, accountsById, categoriesById)
            TYPE_TRANSFER -> validateTransfer(record, accountsById)
            else -> fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        }
    }

    private fun validateIncome(
        record: TransactionBackupRecord,
        accountsById: Map<String, Account>,
        categoriesById: Map<String, Category>
    ): Outcome<Transaction> {
        if (anyNonNull(
                record.sourceAccountId,
                record.sentAmountMinorUnits,
                record.sentCurrencyCode,
                record.receivedAmountMinorUnits,
                record.receivedCurrencyCode,
                record.transferRateFromCurrencyCode,
                record.transferRateToCurrencyCode,
                record.transferRateToPerFrom,
                record.transferRateAppliedAtUtc,
                record.transferFeeForId
            )
        ) {
            return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        }
        val destinationAccountId = record.destinationAccountId
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val amountMinorUnits = record.amountMinorUnits
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val amountCurrencyCode = record.amountCurrencyCode
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        if (destinationAccountId.isBlank()) {
            return fail(BackupValidationErrorReason.BLANK_IDENTIFIER)
        }
        if (amountMinorUnits <= 0L) return fail(BackupValidationErrorReason.INVALID_AMOUNT)
        val currency = parseCurrency(amountCurrencyCode)
            ?: return fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        val account = accountsById[destinationAccountId]
            ?: return fail(BackupValidationErrorReason.MISSING_ACCOUNT_REFERENCE)
        if (account.currency != currency) {
            return fail(BackupValidationErrorReason.CURRENCY_MISMATCH)
        }
        val categoryId = record.categoryId
        if (categoryId != null) {
            if (categoryId.isBlank()) return fail(BackupValidationErrorReason.BLANK_IDENTIFIER)
            val category = categoriesById[categoryId]
                ?: return fail(BackupValidationErrorReason.MISSING_CATEGORY_REFERENCE)
            if (category.type != CategoryType.INCOME) {
                return fail(BackupValidationErrorReason.CATEGORY_TYPE_MISMATCH)
            }
        }
        val reportingRate = validateReportingRate(record, currency).getOrElse { return Outcome.Err(it) }

        return Outcome.Ok(
            IncomeTransaction(
                id = record.id,
                occurredAt = Instant.ofEpochMilli(record.occurredAtUtc),
                createdAt = Instant.ofEpochMilli(record.createdAtUtc),
                note = record.note,
                voidedAt = record.voidedAtUtc?.let(Instant::ofEpochMilli),
                destinationAccountId = destinationAccountId,
                amount = Money(amountMinorUnits, currency),
                categoryId = categoryId,
                reportingRate = reportingRate
            )
        )
    }

    private fun validateExpense(
        record: TransactionBackupRecord,
        accountsById: Map<String, Account>,
        categoriesById: Map<String, Category>
    ): Outcome<Transaction> {
        if (anyNonNull(
                record.destinationAccountId,
                record.sentAmountMinorUnits,
                record.sentCurrencyCode,
                record.receivedAmountMinorUnits,
                record.receivedCurrencyCode,
                record.transferRateFromCurrencyCode,
                record.transferRateToCurrencyCode,
                record.transferRateToPerFrom,
                record.transferRateAppliedAtUtc
            )
        ) {
            return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        }
        val sourceAccountId = record.sourceAccountId
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val amountMinorUnits = record.amountMinorUnits
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val amountCurrencyCode = record.amountCurrencyCode
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val categoryId = record.categoryId
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        if (sourceAccountId.isBlank() || categoryId.isBlank()) {
            return fail(BackupValidationErrorReason.BLANK_IDENTIFIER)
        }
        if (record.transferFeeForId != null && record.transferFeeForId.isBlank()) {
            return fail(BackupValidationErrorReason.BLANK_IDENTIFIER)
        }
        if (amountMinorUnits <= 0L) return fail(BackupValidationErrorReason.INVALID_AMOUNT)
        val currency = parseCurrency(amountCurrencyCode)
            ?: return fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        val account = accountsById[sourceAccountId]
            ?: return fail(BackupValidationErrorReason.MISSING_ACCOUNT_REFERENCE)
        if (account.currency != currency) {
            return fail(BackupValidationErrorReason.CURRENCY_MISMATCH)
        }
        val category = categoriesById[categoryId]
            ?: return fail(BackupValidationErrorReason.MISSING_CATEGORY_REFERENCE)
        if (category.type != CategoryType.EXPENSE) {
            return fail(BackupValidationErrorReason.CATEGORY_TYPE_MISMATCH)
        }
        val reportingRate = validateReportingRate(record, currency).getOrElse { return Outcome.Err(it) }

        return Outcome.Ok(
            ExpenseTransaction(
                id = record.id,
                occurredAt = Instant.ofEpochMilli(record.occurredAtUtc),
                createdAt = Instant.ofEpochMilli(record.createdAtUtc),
                note = record.note,
                voidedAt = record.voidedAtUtc?.let(Instant::ofEpochMilli),
                sourceAccountId = sourceAccountId,
                amount = Money(amountMinorUnits, currency),
                categoryId = categoryId,
                reportingRate = reportingRate,
                transferFeeForId = record.transferFeeForId
            )
        )
    }

    private fun validateTransfer(
        record: TransactionBackupRecord,
        accountsById: Map<String, Account>
    ): Outcome<Transaction> {
        if (anyNonNull(
                record.amountMinorUnits,
                record.amountCurrencyCode,
                record.categoryId,
                record.reportingCurrencyCode,
                record.reportingEgpPerUnit,
                record.reportingRecordedAtUtc,
                record.transferFeeForId
            )
        ) {
            return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        }
        val sourceAccountId = record.sourceAccountId
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val destinationAccountId = record.destinationAccountId
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val sentMinorUnits = record.sentAmountMinorUnits
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val sentCurrencyCode = record.sentCurrencyCode
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val receivedMinorUnits = record.receivedAmountMinorUnits
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val receivedCurrencyCode = record.receivedCurrencyCode
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        if (sourceAccountId.isBlank() || destinationAccountId.isBlank()) {
            return fail(BackupValidationErrorReason.BLANK_IDENTIFIER)
        }
        if (sourceAccountId == destinationAccountId) {
            return fail(BackupValidationErrorReason.INVALID_TRANSFER_ACCOUNTS)
        }
        if (sentMinorUnits <= 0L || receivedMinorUnits <= 0L) {
            return fail(BackupValidationErrorReason.INVALID_AMOUNT)
        }
        val sentCurrency = parseCurrency(sentCurrencyCode)
            ?: return fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        val receivedCurrency = parseCurrency(receivedCurrencyCode)
            ?: return fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        val sourceAccount = accountsById[sourceAccountId]
            ?: return fail(BackupValidationErrorReason.MISSING_ACCOUNT_REFERENCE)
        val destinationAccount = accountsById[destinationAccountId]
            ?: return fail(BackupValidationErrorReason.MISSING_ACCOUNT_REFERENCE)
        if (sourceAccount.currency != sentCurrency || destinationAccount.currency != receivedCurrency) {
            return fail(BackupValidationErrorReason.CURRENCY_MISMATCH)
        }

        val appliedRate = validateTransferRate(record, sentCurrency, receivedCurrency, sentMinorUnits, receivedMinorUnits)
            .getOrElse { return Outcome.Err(it) }

        return Outcome.Ok(
            TransferTransaction(
                id = record.id,
                occurredAt = Instant.ofEpochMilli(record.occurredAtUtc),
                createdAt = Instant.ofEpochMilli(record.createdAtUtc),
                note = record.note,
                voidedAt = record.voidedAtUtc?.let(Instant::ofEpochMilli),
                sourceAccountId = sourceAccountId,
                destinationAccountId = destinationAccountId,
                sentAmount = Money(sentMinorUnits, sentCurrency),
                receivedAmount = Money(receivedMinorUnits, receivedCurrency),
                appliedRate = appliedRate
            )
        )
    }

    private fun validateReportingRate(
        record: TransactionBackupRecord,
        expectedCurrency: Currency
    ): Outcome<ReportingRateSnapshot> {
        val currencyCode = record.reportingCurrencyCode
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val rawRate = record.reportingEgpPerUnit
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val recordedAt = record.reportingRecordedAtUtc
            ?: return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        val rateCurrency = parseCurrency(currencyCode)
            ?: return fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        if (rateCurrency != expectedCurrency) {
            return fail(BackupValidationErrorReason.CURRENCY_MISMATCH)
        }
        val parsedRate = parseCanonicalRate(rawRate).getOrElse { return Outcome.Err(it) }
        if (expectedCurrency == Currency.EGP && parsedRate.compareTo(BigDecimal.ONE) != 0) {
            return fail(BackupValidationErrorReason.INVALID_EXCHANGE_RATE)
        }
        return Outcome.Ok(
            ReportingRateSnapshot(
                currency = rateCurrency,
                egpPerUnit = parsedRate,
                recordedAt = Instant.ofEpochMilli(recordedAt)
            )
        )
    }

    private fun validateTransferRate(
        record: TransactionBackupRecord,
        sentCurrency: Currency,
        receivedCurrency: Currency,
        sentMinorUnits: Long,
        receivedMinorUnits: Long
    ): Outcome<TransferRateSnapshot?> {
        val rateFields = listOf(
            record.transferRateFromCurrencyCode,
            record.transferRateToCurrencyCode,
            record.transferRateToPerFrom,
            record.transferRateAppliedAtUtc
        )
        val allNull = rateFields.all { it == null }
        val anyNull = rateFields.any { it == null }
        if (!allNull && anyNull) {
            return fail(BackupValidationErrorReason.INVALID_SUBTYPE_COLUMNS)
        }

        if (sentCurrency == receivedCurrency) {
            if (sentMinorUnits != receivedMinorUnits) {
                return fail(BackupValidationErrorReason.INVALID_AMOUNT)
            }
            if (!allNull) {
                return fail(BackupValidationErrorReason.INVALID_EXCHANGE_RATE)
            }
            return Outcome.Ok(null)
        }

        if (allNull) {
            return fail(BackupValidationErrorReason.INVALID_EXCHANGE_RATE)
        }
        val fromCurrency = parseCurrency(record.transferRateFromCurrencyCode!!)
            ?: return fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        val toCurrency = parseCurrency(record.transferRateToCurrencyCode!!)
            ?: return fail(BackupValidationErrorReason.INVALID_ENUM_VALUE)
        if (fromCurrency == toCurrency ||
            fromCurrency != sentCurrency ||
            toCurrency != receivedCurrency
        ) {
            return fail(BackupValidationErrorReason.INVALID_EXCHANGE_RATE)
        }
        val parsedRate = parseCanonicalRate(record.transferRateToPerFrom!!).getOrElse { return Outcome.Err(it) }
        return Outcome.Ok(
            TransferRateSnapshot(
                fromCurrency = fromCurrency,
                toCurrency = toCurrency,
                toPerFrom = parsedRate,
                appliedAt = Instant.ofEpochMilli(record.transferRateAppliedAtUtc!!)
            )
        )
    }

    private fun validateTransferFeeRelationships(
        transactions: List<Transaction>,
        transactionsById: Map<String, Transaction>
    ): BackupImportError? {
        val seenFeeParents = HashSet<String>()
        for (transaction in transactions) {
            if (transaction !is ExpenseTransaction) continue
            val parentId = transaction.transferFeeForId ?: continue
            if (parentId == transaction.id) {
                return BackupImportError.ValidationFailed(
                    BackupValidationErrorReason.INVALID_TRANSFER_FEE_PARENT
                )
            }
            // Voided parent transfers remain valid for historical restore.
            val parent = transactionsById[parentId]
                ?: return BackupImportError.ValidationFailed(
                    BackupValidationErrorReason.MISSING_TRANSFER_FEE_PARENT
                )
            val parentTransfer = parent as? TransferTransaction
                ?: return BackupImportError.ValidationFailed(
                    BackupValidationErrorReason.INVALID_TRANSFER_FEE_PARENT
                )
            if (transaction.sourceAccountId != parentTransfer.sourceAccountId) {
                return BackupImportError.ValidationFailed(
                    BackupValidationErrorReason.INVALID_TRANSFER_FEE_PARENT
                )
            }
            if (transaction.amount.currency != parentTransfer.sentAmount.currency) {
                return BackupImportError.ValidationFailed(
                    BackupValidationErrorReason.CURRENCY_MISMATCH
                )
            }
            if (!seenFeeParents.add(parentId)) {
                return BackupImportError.ValidationFailed(
                    BackupValidationErrorReason.DUPLICATE_TRANSFER_FEE_PARENT
                )
            }
        }
        return null
    }

    private fun validateExactArithmetic(
        accounts: List<Account>,
        openingBalances: List<OpeningBalance>,
        transactions: List<Transaction>
    ): BackupImportError? {
        return try {
            calculateAccountBalancesUseCase(
                accounts = accounts,
                transactions = transactions,
                openingBalances = openingBalances
            )
            // Verify full-ledger EGP summary conversion and net subtraction cannot overflow Long.
            val voidedTransferIds =
                LedgerCalculationSupport.validateLedgerAndFindVoidedTransferIds(transactions)
            var totalIncomeEgp = BigDecimal.ZERO
            var totalExpenseEgp = BigDecimal.ZERO
            for (tx in transactions) {
                if (LedgerCalculationSupport.isExcludedFromCalculations(tx, voidedTransferIds)) {
                    continue
                }
                when (tx) {
                    is IncomeTransaction -> totalIncomeEgp = totalIncomeEgp.add(
                        BigDecimal.valueOf(tx.amount.minorUnits, tx.amount.currency.minorUnitDigits)
                            .multiply(tx.reportingRate.egpPerUnit)
                    )
                    is ExpenseTransaction -> totalExpenseEgp = totalExpenseEgp.add(
                        BigDecimal.valueOf(tx.amount.minorUnits, tx.amount.currency.minorUnitDigits)
                            .multiply(tx.reportingRate.egpPerUnit)
                    )
                    is TransferTransaction -> Unit
                }
            }
            val incomeMoney = Money.fromMajorUnits(totalIncomeEgp, Currency.EGP)
            val expenseMoney = Money.fromMajorUnits(totalExpenseEgp, Currency.EGP)
            Math.subtractExact(incomeMoney.minorUnits, expenseMoney.minorUnits)
            null
        } catch (_: ArithmeticException) {
            BackupImportError.ValidationFailed(BackupValidationErrorReason.ARITHMETIC_OVERFLOW)
        }
    }

    private fun parseCanonicalRate(raw: String): Outcome<BigDecimal> {
        if (raw.length > BackupFormatConstants.MAX_DECIMAL_STRING_LENGTH ||
            !PLAIN_DECIMAL_REGEX.matches(raw)
        ) {
            return fail(BackupValidationErrorReason.INVALID_DECIMAL_FORMAT)
        }
        val parsed = try {
            BigDecimal(raw)
        } catch (_: NumberFormatException) {
            return fail(BackupValidationErrorReason.INVALID_DECIMAL_FORMAT)
        }
        if (parsed.signum() <= 0) {
            return fail(BackupValidationErrorReason.INVALID_EXCHANGE_RATE)
        }
        val normalized = parsed.stripTrailingZeros()
        if (normalized.scale() > MAX_EXCHANGE_RATE_SCALE) {
            return fail(BackupValidationErrorReason.INVALID_EXCHANGE_RATE)
        }
        if (normalized.toPlainString() != raw) {
            return fail(BackupValidationErrorReason.INVALID_DECIMAL_FORMAT)
        }
        return Outcome.Ok(parsed)
    }

    private fun buildWarnings(
        categoriesEmpty: Boolean,
        markerKeys: Set<String>
    ): List<BackupImportWarning> =
        if (categoriesEmpty && BackupFormatConstants.STARTER_CATEGORIES_MARKER_KEY !in markerKeys) {
            listOf(BackupImportWarning.EmptyCategoriesWithoutStarterMarker)
        } else {
            emptyList()
        }

    private fun parseAccountType(raw: String): AccountType? = when (raw) {
        "CASH" -> AccountType.CASH
        "BANK" -> AccountType.BANK
        "WALLET" -> AccountType.WALLET
        else -> null
    }

    private fun parseCategoryType(raw: String): CategoryType? = when (raw) {
        "INCOME" -> CategoryType.INCOME
        "EXPENSE" -> CategoryType.EXPENSE
        else -> null
    }

    private fun parseCurrency(raw: String): Currency? = when (raw) {
        "EGP" -> Currency.EGP
        "SAR" -> Currency.SAR
        "USD" -> Currency.USD
        else -> null
    }

    private fun anyNonNull(vararg values: Any?): Boolean = values.any { it != null }

    private fun failure(reason: BackupValidationErrorReason): BackupImportResult.Failure =
        BackupImportResult.Failure(BackupImportError.ValidationFailed(reason))

    private fun fail(reason: BackupValidationErrorReason): Outcome.Err =
        Outcome.Err(BackupImportResult.Failure(BackupImportError.ValidationFailed(reason)))

    private sealed interface Outcome<out T> {
        data class Ok<T>(val value: T) : Outcome<T>
        data class Err(val failure: BackupImportResult.Failure) : Outcome<Nothing>
    }

    private inline fun <T> Outcome<T>.getOrElse(onError: (BackupImportResult.Failure) -> Nothing): T =
        when (this) {
            is Outcome.Ok -> value
            is Outcome.Err -> onError(failure)
        }

    private companion object {
        const val TYPE_INCOME = "INCOME"
        const val TYPE_EXPENSE = "EXPENSE"
        const val TYPE_TRANSFER = "TRANSFER"
        const val MAX_EXCHANGE_RATE_SCALE = 8
        val PLAIN_DECIMAL_REGEX = Regex("^[0-9]+(\\.[0-9]+)?$")
    }
}
