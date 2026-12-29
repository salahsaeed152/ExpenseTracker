package com.ward.expensetracker.feature.backup.data.serialization

import android.util.JsonReader
import android.util.JsonToken
import android.util.MalformedJsonException
import com.ward.expensetracker.feature.backup.domain.model.AccountBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportError
import com.ward.expensetracker.feature.backup.domain.model.BackupParseException
import com.ward.expensetracker.feature.backup.domain.model.CategoryBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.InitializationMarkerBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.OpeningBalanceBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.ParsedBackup
import com.ward.expensetracker.feature.backup.domain.model.TransactionBackupRecord
import com.ward.expensetracker.feature.backup.domain.repository.BackupParser
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Strictly parses a UTF-8 backup JSON stream using the built-in [JsonReader].
 *
 * Guarantees:
 * - Never closes the caller-owned [InputStream].
 * - Never logs JSON content, values, IDs, or notes.
 * - Rejects malformed/truncated JSON, trailing content, invalid UTF-8, duplicate object keys,
 *   missing required fields (distinct from explicit JSON `null`), wrong token types, and
 *   floating-point/exponent/overflowing integer representations.
 * - Records unknown-key presence without rejecting mid-stream so version-based compatibility can
 *   be decided after envelope metadata is parsed, independent of JSON property order.
 * - Enforces nesting-depth and token-count safety limits.
 */
@Singleton
class BackupJsonParser internal constructor(
    private val maxSkipDepth: Int,
    private val maxJsonTokens: Int
) : BackupParser {

    @Inject
    constructor() : this(
        maxSkipDepth = BackupFormatConstants.MAX_UNKNOWN_SKIP_DEPTH,
        maxJsonTokens = BackupFormatConstants.MAX_JSON_TOKENS
    )

    override fun parse(inputStream: InputStream): ParsedBackup {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val reader = JsonReader(InputStreamReader(inputStream, decoder).buffered())
        reader.isLenient = false
        val state = ParseState(maxSkipDepth = maxSkipDepth, maxJsonTokens = maxJsonTokens)

        return try {
            val envelope = readRootEnvelope(reader, state)
            if (safePeek(reader) != JsonToken.END_DOCUMENT) {
                throw BackupParseException(BackupImportError.MalformedJson)
            }
            ParsedBackup(
                envelope = envelope,
                hasUnknownKeys = state.hasUnknownKeys
            )
        } catch (e: BackupParseException) {
            throw e
        } catch (_: MalformedJsonException) {
            throw BackupParseException(BackupImportError.MalformedJson)
        } catch (_: EOFException) {
            throw BackupParseException(BackupImportError.MalformedJson)
        } catch (_: CharacterCodingException) {
            throw BackupParseException(BackupImportError.MalformedJson)
        } catch (_: IOException) {
            throw BackupParseException(BackupImportError.ReadFailed)
        } catch (_: IllegalStateException) {
            throw BackupParseException(BackupImportError.MalformedJson)
        }
    }

    private fun readRootEnvelope(reader: JsonReader, state: ParseState): BackupEnvelope {
        var applicationId: String? = null
        var backupFormatVersion: Int? = null
        var minCompatibleBackupVersion: Int? = null
        var databaseSchemaVersion: Int? = null
        var createdAtUtc: Long? = null
        var data: BackupDataSnapshot? = null

        readStrictObject(reader, state, ROOT_REQUIRED_KEYS) { key ->
            when (key) {
                KEY_APPLICATION_ID -> applicationId = readRequiredString(reader, state)
                KEY_BACKUP_FORMAT_VERSION -> backupFormatVersion = readRequiredInt(reader, state)
                KEY_MIN_COMPATIBLE_BACKUP_VERSION ->
                    minCompatibleBackupVersion = readRequiredInt(reader, state)
                KEY_DATABASE_SCHEMA_VERSION ->
                    databaseSchemaVersion = readRequiredInt(reader, state)
                KEY_CREATED_AT_UTC -> createdAtUtc = readRequiredLong(reader, state)
                KEY_DATA -> data = readDataSnapshot(reader, state)
                else -> {
                    state.hasUnknownKeys = true
                    skipValueBounded(reader, state, depth = 1)
                }
            }
        }

        return BackupEnvelope(
            applicationId = applicationId!!,
            backupFormatVersion = backupFormatVersion!!,
            minCompatibleBackupVersion = minCompatibleBackupVersion!!,
            databaseSchemaVersion = databaseSchemaVersion!!,
            createdAtUtc = createdAtUtc!!,
            data = data!!
        )
    }

    private fun readDataSnapshot(reader: JsonReader, state: ParseState): BackupDataSnapshot {
        var accounts: List<AccountBackupRecord>? = null
        var categories: List<CategoryBackupRecord>? = null
        var openingBalances: List<OpeningBalanceBackupRecord>? = null
        var transactions: List<TransactionBackupRecord>? = null
        var initializationMarkers: List<InitializationMarkerBackupRecord>? = null

        readStrictObject(reader, state, DATA_REQUIRED_KEYS) { key ->
            when (key) {
                KEY_ACCOUNTS -> accounts = readArray(reader, state) { readAccount(reader, state) }
                KEY_CATEGORIES ->
                    categories = readArray(reader, state) { readCategory(reader, state) }
                KEY_OPENING_BALANCES ->
                    openingBalances = readArray(reader, state) { readOpeningBalance(reader, state) }
                KEY_TRANSACTIONS ->
                    transactions = readArray(reader, state) { readTransaction(reader, state) }
                KEY_INITIALIZATION_MARKERS ->
                    initializationMarkers =
                        readArray(reader, state) { readInitializationMarker(reader, state) }
                else -> {
                    state.hasUnknownKeys = true
                    skipValueBounded(reader, state, depth = 2)
                }
            }
        }

        return BackupDataSnapshot(
            accounts = accounts!!,
            categories = categories!!,
            openingBalances = openingBalances!!,
            transactions = transactions!!,
            initializationMarkers = initializationMarkers!!
        )
    }

    private fun readAccount(reader: JsonReader, state: ParseState): AccountBackupRecord {
        var id: String? = null
        var name: String? = null
        var accountType: String? = null
        var currencyCode: String? = null
        var createdAtUtc: Long? = null
        var updatedAtUtc: Long? = null
        var archivedAtUtc: Long? = null

        readStrictObject(reader, state, ACCOUNT_REQUIRED_KEYS) { key ->
            when (key) {
                "id" -> id = readRequiredString(reader, state)
                "name" -> name = readRequiredString(reader, state)
                "accountType" -> accountType = readRequiredString(reader, state)
                "currencyCode" -> currencyCode = readRequiredString(reader, state)
                "createdAtUtc" -> createdAtUtc = readRequiredLong(reader, state)
                "updatedAtUtc" -> updatedAtUtc = readRequiredLong(reader, state)
                "archivedAtUtc" -> archivedAtUtc = readNullableLong(reader, state)
                else -> {
                    state.hasUnknownKeys = true
                    skipValueBounded(reader, state, depth = 4)
                }
            }
        }

        return AccountBackupRecord(
            id = id!!,
            name = name!!,
            accountType = accountType!!,
            currencyCode = currencyCode!!,
            createdAtUtc = createdAtUtc!!,
            updatedAtUtc = updatedAtUtc!!,
            archivedAtUtc = archivedAtUtc
        )
    }

    private fun readCategory(reader: JsonReader, state: ParseState): CategoryBackupRecord {
        var id: String? = null
        var name: String? = null
        var categoryType: String? = null
        var createdAtUtc: Long? = null
        var updatedAtUtc: Long? = null
        var archivedAtUtc: Long? = null

        readStrictObject(reader, state, CATEGORY_REQUIRED_KEYS) { key ->
            when (key) {
                "id" -> id = readRequiredString(reader, state)
                "name" -> name = readRequiredString(reader, state)
                "categoryType" -> categoryType = readRequiredString(reader, state)
                "createdAtUtc" -> createdAtUtc = readRequiredLong(reader, state)
                "updatedAtUtc" -> updatedAtUtc = readRequiredLong(reader, state)
                "archivedAtUtc" -> archivedAtUtc = readNullableLong(reader, state)
                else -> {
                    state.hasUnknownKeys = true
                    skipValueBounded(reader, state, depth = 4)
                }
            }
        }

        return CategoryBackupRecord(
            id = id!!,
            name = name!!,
            categoryType = categoryType!!,
            createdAtUtc = createdAtUtc!!,
            updatedAtUtc = updatedAtUtc!!,
            archivedAtUtc = archivedAtUtc
        )
    }

    private fun readOpeningBalance(
        reader: JsonReader,
        state: ParseState
    ): OpeningBalanceBackupRecord {
        var id: String? = null
        var accountId: String? = null
        var amountMinorUnits: Long? = null
        var amountCurrencyCode: String? = null
        var effectiveAtUtc: Long? = null
        var createdAtUtc: Long? = null

        readStrictObject(reader, state, OPENING_BALANCE_REQUIRED_KEYS) { key ->
            when (key) {
                "id" -> id = readRequiredString(reader, state)
                "accountId" -> accountId = readRequiredString(reader, state)
                "amountMinorUnits" -> amountMinorUnits = readRequiredLong(reader, state)
                "amountCurrencyCode" -> amountCurrencyCode = readRequiredString(reader, state)
                "effectiveAtUtc" -> effectiveAtUtc = readRequiredLong(reader, state)
                "createdAtUtc" -> createdAtUtc = readRequiredLong(reader, state)
                else -> {
                    state.hasUnknownKeys = true
                    skipValueBounded(reader, state, depth = 4)
                }
            }
        }

        return OpeningBalanceBackupRecord(
            id = id!!,
            accountId = accountId!!,
            amountMinorUnits = amountMinorUnits!!,
            amountCurrencyCode = amountCurrencyCode!!,
            effectiveAtUtc = effectiveAtUtc!!,
            createdAtUtc = createdAtUtc!!
        )
    }

    private fun readTransaction(reader: JsonReader, state: ParseState): TransactionBackupRecord {
        var id: String? = null
        var transactionType: String? = null
        var occurredAtUtc: Long? = null
        var createdAtUtc: Long? = null
        var note: String? = null
        var voidedAtUtc: Long? = null
        var sourceAccountId: String? = null
        var destinationAccountId: String? = null
        var amountMinorUnits: Long? = null
        var amountCurrencyCode: String? = null
        var categoryId: String? = null
        var reportingCurrencyCode: String? = null
        var reportingEgpPerUnit: String? = null
        var reportingRecordedAtUtc: Long? = null
        var sentAmountMinorUnits: Long? = null
        var sentCurrencyCode: String? = null
        var receivedAmountMinorUnits: Long? = null
        var receivedCurrencyCode: String? = null
        var transferRateFromCurrencyCode: String? = null
        var transferRateToCurrencyCode: String? = null
        var transferRateToPerFrom: String? = null
        var transferRateAppliedAtUtc: Long? = null
        var transferFeeForId: String? = null

        readStrictObject(reader, state, TRANSACTION_REQUIRED_KEYS) { key ->
            when (key) {
                "id" -> id = readRequiredString(reader, state)
                "transactionType" -> transactionType = readRequiredString(reader, state)
                "occurredAtUtc" -> occurredAtUtc = readRequiredLong(reader, state)
                "createdAtUtc" -> createdAtUtc = readRequiredLong(reader, state)
                "note" -> note = readNullableString(reader, state)
                "voidedAtUtc" -> voidedAtUtc = readNullableLong(reader, state)
                "sourceAccountId" -> sourceAccountId = readNullableString(reader, state)
                "destinationAccountId" -> destinationAccountId = readNullableString(reader, state)
                "amountMinorUnits" -> amountMinorUnits = readNullableLong(reader, state)
                "amountCurrencyCode" -> amountCurrencyCode = readNullableString(reader, state)
                "categoryId" -> categoryId = readNullableString(reader, state)
                "reportingCurrencyCode" ->
                    reportingCurrencyCode = readNullableString(reader, state)
                "reportingEgpPerUnit" -> reportingEgpPerUnit = readNullableString(reader, state)
                "reportingRecordedAtUtc" ->
                    reportingRecordedAtUtc = readNullableLong(reader, state)
                "sentAmountMinorUnits" -> sentAmountMinorUnits = readNullableLong(reader, state)
                "sentCurrencyCode" -> sentCurrencyCode = readNullableString(reader, state)
                "receivedAmountMinorUnits" ->
                    receivedAmountMinorUnits = readNullableLong(reader, state)
                "receivedCurrencyCode" -> receivedCurrencyCode = readNullableString(reader, state)
                "transferRateFromCurrencyCode" ->
                    transferRateFromCurrencyCode = readNullableString(reader, state)
                "transferRateToCurrencyCode" ->
                    transferRateToCurrencyCode = readNullableString(reader, state)
                "transferRateToPerFrom" ->
                    transferRateToPerFrom = readNullableString(reader, state)
                "transferRateAppliedAtUtc" ->
                    transferRateAppliedAtUtc = readNullableLong(reader, state)
                "transferFeeForId" -> transferFeeForId = readNullableString(reader, state)
                else -> {
                    state.hasUnknownKeys = true
                    skipValueBounded(reader, state, depth = 4)
                }
            }
        }

        return TransactionBackupRecord(
            id = id!!,
            transactionType = transactionType!!,
            occurredAtUtc = occurredAtUtc!!,
            createdAtUtc = createdAtUtc!!,
            note = note,
            voidedAtUtc = voidedAtUtc,
            sourceAccountId = sourceAccountId,
            destinationAccountId = destinationAccountId,
            amountMinorUnits = amountMinorUnits,
            amountCurrencyCode = amountCurrencyCode,
            categoryId = categoryId,
            reportingCurrencyCode = reportingCurrencyCode,
            reportingEgpPerUnit = reportingEgpPerUnit,
            reportingRecordedAtUtc = reportingRecordedAtUtc,
            sentAmountMinorUnits = sentAmountMinorUnits,
            sentCurrencyCode = sentCurrencyCode,
            receivedAmountMinorUnits = receivedAmountMinorUnits,
            receivedCurrencyCode = receivedCurrencyCode,
            transferRateFromCurrencyCode = transferRateFromCurrencyCode,
            transferRateToCurrencyCode = transferRateToCurrencyCode,
            transferRateToPerFrom = transferRateToPerFrom,
            transferRateAppliedAtUtc = transferRateAppliedAtUtc,
            transferFeeForId = transferFeeForId
        )
    }

    private fun readInitializationMarker(
        reader: JsonReader,
        state: ParseState
    ): InitializationMarkerBackupRecord {
        var key: String? = null
        var completedAtUtc: Long? = null

        readStrictObject(reader, state, INITIALIZATION_MARKER_REQUIRED_KEYS) { name ->
            when (name) {
                "key" -> key = readRequiredString(reader, state)
                "completedAtUtc" -> completedAtUtc = readRequiredLong(reader, state)
                else -> {
                    state.hasUnknownKeys = true
                    skipValueBounded(reader, state, depth = 4)
                }
            }
        }

        return InitializationMarkerBackupRecord(
            key = key!!,
            completedAtUtc = completedAtUtc!!
        )
    }

    private fun readStrictObject(
        reader: JsonReader,
        state: ParseState,
        requiredKeys: Set<String>,
        onEntry: (String) -> Unit
    ) {
        val next = safePeek(reader)
        if (next == JsonToken.END_DOCUMENT) {
            throw BackupParseException(BackupImportError.MalformedJson)
        }
        if (next != JsonToken.BEGIN_OBJECT) {
            throw BackupParseException(BackupImportError.InvalidFieldType)
        }
        state.consumeToken()
        reader.beginObject()
        val seenKeys = HashSet<String>(requiredKeys.size)
        while (reader.hasNext()) {
            if (safePeek(reader) != JsonToken.NAME) {
                throw BackupParseException(BackupImportError.MalformedJson)
            }
            state.consumeToken()
            val name = reader.nextName()
            if (!seenKeys.add(name)) {
                throw BackupParseException(BackupImportError.DuplicateJsonKey)
            }
            onEntry(name)
        }
        state.consumeToken()
        reader.endObject()

        if (!seenKeys.containsAll(requiredKeys)) {
            throw BackupParseException(BackupImportError.MissingRequiredField)
        }
    }

    private fun <T> readArray(
        reader: JsonReader,
        state: ParseState,
        readElement: () -> T
    ): List<T> {
        if (safePeek(reader) != JsonToken.BEGIN_ARRAY) {
            throw BackupParseException(BackupImportError.InvalidFieldType)
        }
        state.consumeToken()
        reader.beginArray()
        val items = ArrayList<T>()
        while (reader.hasNext()) {
            items.add(readElement())
        }
        state.consumeToken()
        reader.endArray()
        return items
    }

    private fun readRequiredString(reader: JsonReader, state: ParseState): String {
        if (safePeek(reader) != JsonToken.STRING) {
            throw BackupParseException(BackupImportError.InvalidFieldType)
        }
        state.consumeToken()
        return reader.nextString()
    }

    private fun readNullableString(reader: JsonReader, state: ParseState): String? =
        when (safePeek(reader)) {
            JsonToken.NULL -> {
                state.consumeToken()
                reader.nextNull()
                null
            }
            JsonToken.STRING -> {
                state.consumeToken()
                reader.nextString()
            }
            else -> throw BackupParseException(BackupImportError.InvalidFieldType)
        }

    private fun readRequiredLong(reader: JsonReader, state: ParseState): Long {
        if (safePeek(reader) != JsonToken.NUMBER) {
            throw BackupParseException(BackupImportError.InvalidFieldType)
        }
        state.consumeToken()
        return parseStrictLong(reader.nextString())
    }

    private fun readNullableLong(reader: JsonReader, state: ParseState): Long? =
        when (safePeek(reader)) {
            JsonToken.NULL -> {
                state.consumeToken()
                reader.nextNull()
                null
            }
            JsonToken.NUMBER -> {
                state.consumeToken()
                parseStrictLong(reader.nextString())
            }
            else -> throw BackupParseException(BackupImportError.InvalidFieldType)
        }

    private fun readRequiredInt(reader: JsonReader, state: ParseState): Int {
        val value = readRequiredLong(reader, state)
        if (value < Int.MIN_VALUE || value > Int.MAX_VALUE) {
            throw BackupParseException(BackupImportError.InvalidNumericValue)
        }
        return value.toInt()
    }

    private fun parseStrictLong(raw: String): Long {
        if (!INTEGER_REGEX.matches(raw)) {
            throw BackupParseException(BackupImportError.InvalidNumericValue)
        }
        return raw.toLongOrNull() ?: throw BackupParseException(BackupImportError.InvalidNumericValue)
    }

    private fun skipValueBounded(reader: JsonReader, state: ParseState, depth: Int) {
        if (depth > state.maxSkipDepth) {
            throw BackupParseException(BackupImportError.SafetyLimitExceeded)
        }
        when (safePeek(reader)) {
            JsonToken.BEGIN_OBJECT -> {
                state.consumeToken()
                reader.beginObject()
                val seenKeys = HashSet<String>()
                while (reader.hasNext()) {
                    if (safePeek(reader) != JsonToken.NAME) {
                        throw BackupParseException(BackupImportError.MalformedJson)
                    }
                    state.consumeToken()
                    val name = reader.nextName()
                    if (!seenKeys.add(name)) {
                        throw BackupParseException(BackupImportError.DuplicateJsonKey)
                    }
                    skipValueBounded(reader, state, depth + 1)
                }
                state.consumeToken()
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> {
                state.consumeToken()
                reader.beginArray()
                while (reader.hasNext()) {
                    skipValueBounded(reader, state, depth + 1)
                }
                state.consumeToken()
                reader.endArray()
            }
            JsonToken.STRING -> {
                state.consumeToken()
                reader.nextString()
            }
            JsonToken.NUMBER -> {
                state.consumeToken()
                reader.nextString()
            }
            JsonToken.BOOLEAN -> {
                state.consumeToken()
                reader.nextBoolean()
            }
            JsonToken.NULL -> {
                state.consumeToken()
                reader.nextNull()
            }
            else -> throw BackupParseException(BackupImportError.MalformedJson)
        }
    }

    private fun safePeek(reader: JsonReader): JsonToken = reader.peek()

    private class ParseState(
        val maxSkipDepth: Int,
        val maxJsonTokens: Int
    ) {
        var hasUnknownKeys = false
        private var tokenCount = 0

        fun consumeToken() {
            tokenCount++
            if (tokenCount > maxJsonTokens) {
                throw BackupParseException(BackupImportError.SafetyLimitExceeded)
            }
        }
    }

    private companion object {
        val INTEGER_REGEX = Regex("^-?(0|[1-9][0-9]*)$")

        const val KEY_APPLICATION_ID = "applicationId"
        const val KEY_BACKUP_FORMAT_VERSION = "backupFormatVersion"
        const val KEY_MIN_COMPATIBLE_BACKUP_VERSION = "minCompatibleBackupVersion"
        const val KEY_DATABASE_SCHEMA_VERSION = "databaseSchemaVersion"
        const val KEY_CREATED_AT_UTC = "createdAtUtc"
        const val KEY_DATA = "data"
        const val KEY_ACCOUNTS = "accounts"
        const val KEY_CATEGORIES = "categories"
        const val KEY_OPENING_BALANCES = "openingBalances"
        const val KEY_TRANSACTIONS = "transactions"
        const val KEY_INITIALIZATION_MARKERS = "initializationMarkers"

        val ROOT_REQUIRED_KEYS = setOf(
            KEY_APPLICATION_ID,
            KEY_BACKUP_FORMAT_VERSION,
            KEY_MIN_COMPATIBLE_BACKUP_VERSION,
            KEY_DATABASE_SCHEMA_VERSION,
            KEY_CREATED_AT_UTC,
            KEY_DATA
        )
        val DATA_REQUIRED_KEYS = setOf(
            KEY_ACCOUNTS,
            KEY_CATEGORIES,
            KEY_OPENING_BALANCES,
            KEY_TRANSACTIONS,
            KEY_INITIALIZATION_MARKERS
        )
        val ACCOUNT_REQUIRED_KEYS = setOf(
            "id",
            "name",
            "accountType",
            "currencyCode",
            "createdAtUtc",
            "updatedAtUtc",
            "archivedAtUtc"
        )
        val CATEGORY_REQUIRED_KEYS = setOf(
            "id",
            "name",
            "categoryType",
            "createdAtUtc",
            "updatedAtUtc",
            "archivedAtUtc"
        )
        val OPENING_BALANCE_REQUIRED_KEYS = setOf(
            "id",
            "accountId",
            "amountMinorUnits",
            "amountCurrencyCode",
            "effectiveAtUtc",
            "createdAtUtc"
        )
        val TRANSACTION_REQUIRED_KEYS = setOf(
            "id",
            "transactionType",
            "occurredAtUtc",
            "createdAtUtc",
            "note",
            "voidedAtUtc",
            "sourceAccountId",
            "destinationAccountId",
            "amountMinorUnits",
            "amountCurrencyCode",
            "categoryId",
            "reportingCurrencyCode",
            "reportingEgpPerUnit",
            "reportingRecordedAtUtc",
            "sentAmountMinorUnits",
            "sentCurrencyCode",
            "receivedAmountMinorUnits",
            "receivedCurrencyCode",
            "transferRateFromCurrencyCode",
            "transferRateToCurrencyCode",
            "transferRateToPerFrom",
            "transferRateAppliedAtUtc",
            "transferFeeForId"
        )
        val INITIALIZATION_MARKER_REQUIRED_KEYS = setOf("key", "completedAtUtc")
    }
}
