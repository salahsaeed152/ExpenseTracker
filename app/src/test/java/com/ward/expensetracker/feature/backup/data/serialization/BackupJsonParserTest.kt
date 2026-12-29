package com.ward.expensetracker.feature.backup.data.serialization

import com.ward.expensetracker.feature.backup.domain.model.AccountBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportError
import com.ward.expensetracker.feature.backup.domain.model.BackupParseException
import com.ward.expensetracker.feature.backup.domain.model.CategoryBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.InitializationMarkerBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.OpeningBalanceBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.TransactionBackupRecord
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class BackupJsonParserTest {

    private val codec = BackupJsonCodec()
    private val parser = BackupJsonParser()

    @Test
    fun parsesValidV1BackupExportedByCodecWithoutClosingStream() {
        val envelope = sampleEnvelope()
        val output = ByteArrayOutputStream()
        codec.write(envelope, output)

        val stream = TrackingByteArrayInputStream(output.toByteArray())
        val parsed = parser.parse(stream)

        assertEquals(envelope, parsed.envelope)
        assertFalse(parsed.hasUnknownKeys)
        assertFalse("Parser must not close caller-owned stream", stream.closed)
    }

    @Test
    fun recordsUnknownKeysRegardlessOfPropertyOrder() {
        val json = """
            {
              "futureFlag": {"nested": [1, 2, true, null]},
              "applicationId": "com.ward.expensetracker",
              "data": {
                "accounts": [],
                "categories": [],
                "openingBalances": [],
                "transactions": [],
                "initializationMarkers": [],
                "extraTable": []
              },
              "createdAtUtc": 1000,
              "databaseSchemaVersion": 5,
              "minCompatibleBackupVersion": 1,
              "backupFormatVersion": 2
            }
        """.trimIndent()

        val parsed = parser.parse(json.toUtf8Stream())

        assertTrue(parsed.hasUnknownKeys)
        assertEquals(2, parsed.envelope.backupFormatVersion)
        assertEquals(1, parsed.envelope.minCompatibleBackupVersion)
    }

    @Test
    fun rejectsDuplicateKeysInRootDataRowAndNestedUnknownObject() {
        val duplicateRoot = """
            {
              "applicationId": "com.ward.expensetracker",
              "applicationId": "com.ward.expensetracker",
              "backupFormatVersion": 1,
              "minCompatibleBackupVersion": 1,
              "databaseSchemaVersion": 5,
              "createdAtUtc": 1000,
              "data": {
                "accounts": [],
                "categories": [],
                "openingBalances": [],
                "transactions": [],
                "initializationMarkers": []
              }
            }
        """.trimIndent()
        assertParseError(BackupImportError.DuplicateJsonKey, duplicateRoot)

        val duplicateNestedUnknown = """
            {
              "extra": {"a": 1, "a": 2},
              "applicationId": "com.ward.expensetracker",
              "backupFormatVersion": 2,
              "minCompatibleBackupVersion": 1,
              "databaseSchemaVersion": 5,
              "createdAtUtc": 1000,
              "data": {
                "accounts": [],
                "categories": [],
                "openingBalances": [],
                "transactions": [],
                "initializationMarkers": []
              }
            }
        """.trimIndent()
        assertParseError(BackupImportError.DuplicateJsonKey, duplicateNestedUnknown)

        val duplicateRow = """
            {
              "applicationId": "com.ward.expensetracker",
              "backupFormatVersion": 1,
              "minCompatibleBackupVersion": 1,
              "databaseSchemaVersion": 5,
              "createdAtUtc": 1000,
              "data": {
                "accounts": [{
                  "id": "a1",
                  "id": "a1",
                  "name": "Cash",
                  "accountType": "CASH",
                  "currencyCode": "EGP",
                  "createdAtUtc": 1,
                  "updatedAtUtc": 1,
                  "archivedAtUtc": null
                }],
                "categories": [],
                "openingBalances": [],
                "transactions": [],
                "initializationMarkers": []
              }
            }
        """.trimIndent()
        assertParseError(BackupImportError.DuplicateJsonKey, duplicateRow)
    }

    @Test
    fun distinguishesMissingNullableFieldFromExplicitNull() {
        val missingArchivedAt = """
            {
              "applicationId": "com.ward.expensetracker",
              "backupFormatVersion": 1,
              "minCompatibleBackupVersion": 1,
              "databaseSchemaVersion": 5,
              "createdAtUtc": 1000,
              "data": {
                "accounts": [{
                  "id": "a1",
                  "name": "Cash",
                  "accountType": "CASH",
                  "currencyCode": "EGP",
                  "createdAtUtc": 1,
                  "updatedAtUtc": 1
                }],
                "categories": [],
                "openingBalances": [],
                "transactions": [],
                "initializationMarkers": []
              }
            }
        """.trimIndent()
        assertParseError(BackupImportError.MissingRequiredField, missingArchivedAt)

        val explicitNullArchivedAt = missingArchivedAt.replace(
            "\"updatedAtUtc\": 1",
            "\"updatedAtUtc\": 1, \"archivedAtUtc\": null"
        )
        val parsed = parser.parse(explicitNullArchivedAt.toUtf8Stream())
        assertEquals(null, parsed.envelope.data.accounts.single().archivedAtUtc)
    }

    @Test
    fun rejectsWrongTokenTypesAndDoesNotLeakSensitiveValuesInExceptionMessage() {
        val stringForLong = emptyJson(createdAt = "\"secret-note-12345\"")
        val error = assertParseError(BackupImportError.InvalidFieldType, stringForLong)
        assertFalse(error.message.orEmpty().contains("secret-note-12345"))

        assertParseError(
            BackupImportError.InvalidFieldType,
            emptyJson(appId = "123")
        )
        assertParseError(
            BackupImportError.InvalidFieldType,
            emptyJson(appId = "true")
        )
        assertParseError(
            BackupImportError.InvalidFieldType,
            emptyJson(appId = "null")
        )
        assertParseError(
            BackupImportError.InvalidFieldType,
            """{"applicationId":"com.ward.expensetracker","backupFormatVersion":1,"minCompatibleBackupVersion":1,"databaseSchemaVersion":5,"createdAtUtc":1,"data":[]}"""
        )
    }

    @Test
    fun rejectsFloatingPointExponentLeadingZeroAndOverflowIntegers() {
        assertParseError(BackupImportError.InvalidNumericValue, emptyJson(createdAt = "1.0"))
        assertParseError(BackupImportError.InvalidNumericValue, emptyJson(createdAt = "1e2"))
        assertParseError(BackupImportError.MalformedJson, emptyJson(createdAt = "01"))
        assertParseError(
            BackupImportError.InvalidNumericValue,
            emptyJson(createdAt = "9223372036854775808") // Long.MAX_VALUE + 1
        )
        assertParseError(
            BackupImportError.InvalidNumericValue,
            emptyJson(formatVersion = "2147483648") // Int.MAX_VALUE + 1
        )
    }

    @Test
    fun rejectsEmptyTruncatedTrailingInvalidUtf8AndNonStrictJson() {
        assertParseError(BackupImportError.MalformedJson, "")
        assertParseError(BackupImportError.MalformedJson, "   ")
        assertParseError(BackupImportError.MalformedJson, "{\"applicationId\":\"com.ward.expensetracker\"")
        assertParseError(BackupImportError.MalformedJson, emptyJson() + " {}")
        assertParseError(BackupImportError.MalformedJson, emptyJson().replace("\"data\"", "data"))

        val invalidUtf8 = byteArrayOf(0x7B, 0x22, 0xFF.toByte(), 0xFE.toByte(), 0x22, 0x7D)
        val exception = assertThrows(BackupParseException::class.java) {
            parser.parse(ByteArrayInputStream(invalidUtf8))
        }
        assertEquals(BackupImportError.MalformedJson, exception.error)
    }

    @Test
    fun enforcesUnknownSkipDepthAndTokenLimits() {
        val limitedParser = BackupJsonParser(maxSkipDepth = 3, maxJsonTokens = 40)
        val deeplyNested = """
            {
              "extra": {"l1": {"l2": {"l3": {"l4": 1}}}},
              "applicationId": "com.ward.expensetracker",
              "backupFormatVersion": 2,
              "minCompatibleBackupVersion": 1,
              "databaseSchemaVersion": 5,
              "createdAtUtc": 1000,
              "data": {
                "accounts": [],
                "categories": [],
                "openingBalances": [],
                "transactions": [],
                "initializationMarkers": []
              }
            }
        """.trimIndent()
        val depthError = assertThrows(BackupParseException::class.java) {
            limitedParser.parse(deeplyNested.toUtf8Stream())
        }
        assertEquals(BackupImportError.SafetyLimitExceeded, depthError.error)

        val tokenLimited = BackupJsonParser(maxSkipDepth = 32, maxJsonTokens = 10)
        val tokenError = assertThrows(BackupParseException::class.java) {
            tokenLimited.parse(emptyJson().toUtf8Stream())
        }
        assertEquals(BackupImportError.SafetyLimitExceeded, tokenError.error)
    }

    private fun assertParseError(expected: BackupImportError, json: String): BackupParseException {
        val exception = assertThrows(BackupParseException::class.java) {
            parser.parse(json.toUtf8Stream())
        }
        assertEquals(expected, exception.error)
        return exception
    }

    private fun String.toUtf8Stream(): ByteArrayInputStream =
        ByteArrayInputStream(toByteArray(Charsets.UTF_8))

    private fun emptyJson(
        appId: String = "\"com.ward.expensetracker\"",
        formatVersion: String = "1",
        createdAt: String = "1000"
    ): String = """
        {
          "applicationId": $appId,
          "backupFormatVersion": $formatVersion,
          "minCompatibleBackupVersion": 1,
          "databaseSchemaVersion": 5,
          "createdAtUtc": $createdAt,
          "data": {
            "accounts": [],
            "categories": [],
            "openingBalances": [],
            "transactions": [],
            "initializationMarkers": []
          }
        }
    """.trimIndent()

    private fun sampleEnvelope(): BackupEnvelope = BackupEnvelope(
        applicationId = BackupFormatConstants.APPLICATION_ID,
        backupFormatVersion = 1,
        minCompatibleBackupVersion = 1,
        databaseSchemaVersion = 5,
        createdAtUtc = 1_798_556_789_123L,
        data = BackupDataSnapshot(
            accounts = listOf(
                AccountBackupRecord(
                    id = "acc-egp",
                    name = "المحفظة",
                    accountType = "CASH",
                    currencyCode = "EGP",
                    createdAtUtc = 1_000L,
                    updatedAtUtc = 2_000L,
                    archivedAtUtc = null
                ),
                AccountBackupRecord(
                    id = "acc-usd",
                    name = "USD",
                    accountType = "BANK",
                    currencyCode = "USD",
                    createdAtUtc = 1_100L,
                    updatedAtUtc = 3_000L,
                    archivedAtUtc = 3_000L
                )
            ),
            categories = listOf(
                CategoryBackupRecord(
                    id = "cat-food",
                    name = "Food",
                    categoryType = "EXPENSE",
                    createdAtUtc = 1_000L,
                    updatedAtUtc = 1_000L,
                    archivedAtUtc = null
                )
            ),
            openingBalances = listOf(
                OpeningBalanceBackupRecord(
                    id = "ob-1",
                    accountId = "acc-egp",
                    amountMinorUnits = 9_007_199_254_740_993L,
                    amountCurrencyCode = "EGP",
                    effectiveAtUtc = 900L,
                    createdAtUtc = 1_000L
                )
            ),
            transactions = listOf(
                TransactionBackupRecord(
                    id = "tx-inc",
                    transactionType = "INCOME",
                    occurredAtUtc = 4_000L,
                    createdAtUtc = 4_001L,
                    note = "راتب \"يناير\"",
                    voidedAtUtc = null,
                    sourceAccountId = null,
                    destinationAccountId = "acc-egp",
                    amountMinorUnits = 500_000L,
                    amountCurrencyCode = "EGP",
                    categoryId = null,
                    reportingCurrencyCode = "EGP",
                    reportingEgpPerUnit = "1",
                    reportingRecordedAtUtc = 4_001L,
                    sentAmountMinorUnits = null,
                    sentCurrencyCode = null,
                    receivedAmountMinorUnits = null,
                    receivedCurrencyCode = null,
                    transferRateFromCurrencyCode = null,
                    transferRateToCurrencyCode = null,
                    transferRateToPerFrom = null,
                    transferRateAppliedAtUtc = null,
                    transferFeeForId = null
                ),
                TransactionBackupRecord(
                    id = "tx-tr",
                    transactionType = "TRANSFER",
                    occurredAtUtc = 5_000L,
                    createdAtUtc = 5_001L,
                    note = null,
                    voidedAtUtc = 6_000L,
                    sourceAccountId = "acc-egp",
                    destinationAccountId = "acc-usd",
                    amountMinorUnits = null,
                    amountCurrencyCode = null,
                    categoryId = null,
                    reportingCurrencyCode = null,
                    reportingEgpPerUnit = null,
                    reportingRecordedAtUtc = null,
                    sentAmountMinorUnits = 490_000L,
                    sentCurrencyCode = "EGP",
                    receivedAmountMinorUnits = 10_000L,
                    receivedCurrencyCode = "USD",
                    transferRateFromCurrencyCode = "EGP",
                    transferRateToCurrencyCode = "USD",
                    transferRateToPerFrom = "0.02040816",
                    transferRateAppliedAtUtc = 5_000L,
                    transferFeeForId = null
                ),
                TransactionBackupRecord(
                    id = "tx-fee",
                    transactionType = "EXPENSE",
                    occurredAtUtc = 5_000L,
                    createdAtUtc = 5_002L,
                    note = "Fee",
                    voidedAtUtc = null,
                    sourceAccountId = "acc-egp",
                    destinationAccountId = null,
                    amountMinorUnits = 2_500L,
                    amountCurrencyCode = "EGP",
                    categoryId = "cat-food",
                    reportingCurrencyCode = "EGP",
                    reportingEgpPerUnit = "1",
                    reportingRecordedAtUtc = 5_002L,
                    sentAmountMinorUnits = null,
                    sentCurrencyCode = null,
                    receivedAmountMinorUnits = null,
                    receivedCurrencyCode = null,
                    transferRateFromCurrencyCode = null,
                    transferRateToCurrencyCode = null,
                    transferRateToPerFrom = null,
                    transferRateAppliedAtUtc = null,
                    transferFeeForId = "tx-tr"
                )
            ),
            initializationMarkers = listOf(
                InitializationMarkerBackupRecord(
                    key = BackupFormatConstants.STARTER_CATEGORIES_MARKER_KEY,
                    completedAtUtc = 500L
                )
            )
        )
    )

    private class TrackingByteArrayInputStream(bytes: ByteArray) : ByteArrayInputStream(bytes) {
        var closed = false
        override fun close() {
            closed = true
            super.close()
        }
    }
}
