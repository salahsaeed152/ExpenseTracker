package com.ward.expensetracker.feature.backup.data.serialization

import android.util.JsonReader
import android.util.JsonToken
import com.ward.expensetracker.feature.backup.domain.model.AccountBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.CategoryBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.InitializationMarkerBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.OpeningBalanceBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.TransactionBackupRecord
import java.io.ByteArrayOutputStream
import java.io.StringReader
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class BackupJsonCodecTest {

    private val codec = BackupJsonCodec()

    @Test
    fun writesEnvelopeAndAllTablesWithExactFieldsNullsAndPrecision() {
        val extremeMinorUnits = 9_007_199_254_740_993L // > 2^53 to guard against Double rounding
        val extremeTimestamp = 1_798_556_789_123L
        val envelope = BackupEnvelope(
            applicationId = BackupFormatConstants.APPLICATION_ID,
            backupFormatVersion = BackupFormatConstants.FORMAT_VERSION,
            minCompatibleBackupVersion = BackupFormatConstants.MIN_COMPATIBLE_VERSION,
            databaseSchemaVersion = 5,
            createdAtUtc = extremeTimestamp,
            data = BackupDataSnapshot(
                accounts = listOf(
                    AccountBackupRecord(
                        id = "acc-egp",
                        name = "المحفظة النقدية",
                        accountType = "CASH",
                        currencyCode = "EGP",
                        createdAtUtc = 1_000L,
                        updatedAtUtc = 2_000L,
                        archivedAtUtc = null
                    ),
                    AccountBackupRecord(
                        id = "acc-usd",
                        name = "USD Savings",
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
                        name = "Food & Dining",
                        categoryType = "EXPENSE",
                        createdAtUtc = 1_000L,
                        updatedAtUtc = 1_000L,
                        archivedAtUtc = null
                    ),
                    CategoryBackupRecord(
                        id = "cat-old",
                        name = "Legacy",
                        categoryType = "INCOME",
                        createdAtUtc = 1_050L,
                        updatedAtUtc = 2_500L,
                        archivedAtUtc = 2_500L
                    )
                ),
                openingBalances = listOf(
                    OpeningBalanceBackupRecord(
                        id = "ob-1",
                        accountId = "acc-egp",
                        amountMinorUnits = extremeMinorUnits,
                        amountCurrencyCode = "EGP",
                        effectiveAtUtc = 900L,
                        createdAtUtc = 1_000L
                    )
                ),
                transactions = listOf(
                    TransactionBackupRecord(
                        id = "tx-income",
                        transactionType = "INCOME",
                        occurredAtUtc = 4_000L,
                        createdAtUtc = 4_001L,
                        note = "Salary \"Q4\"\nLine 2",
                        voidedAtUtc = null,
                        sourceAccountId = null,
                        destinationAccountId = "acc-egp",
                        amountMinorUnits = 500_000L,
                        amountCurrencyCode = "EGP",
                        categoryId = null,
                        reportingCurrencyCode = "EGP",
                        reportingEgpPerUnit = "1.000000",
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
                        id = "tx-transfer",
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
                        note = "Wire fee",
                        voidedAtUtc = 6_000L,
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
                        transferFeeForId = "tx-transfer"
                    )
                ),
                initializationMarkers = listOf(
                    InitializationMarkerBackupRecord(
                        key = "starter_categories_seeded",
                        completedAtUtc = 500L
                    )
                )
            )
        )

        val rawOutput = TrackingByteArrayOutputStream()
        codec.write(envelope, rawOutput)

        assertTrue("Codec must flush writer output", rawOutput.flushed)
        assertFalse("Codec must not close caller-owned stream", rawOutput.closed)

        val jsonText = rawOutput.toString(Charsets.UTF_8.name())
        assertTrue(
            "Exact Long integer must be serialized without floating-point rounding",
            jsonText.contains("\"amountMinorUnits\":9007199254740993")
        )

        val root = JSONObject(jsonText)
        assertEquals(
            setOf(
                "applicationId",
                "backupFormatVersion",
                "minCompatibleBackupVersion",
                "databaseSchemaVersion",
                "createdAtUtc",
                "data"
            ),
            root.keySet()
        )
        assertEquals("com.ward.expensetracker", root.getString("applicationId"))
        assertEquals(1, root.getInt("backupFormatVersion"))
        assertEquals(1, root.getInt("minCompatibleBackupVersion"))
        assertEquals(5, root.getInt("databaseSchemaVersion"))
        assertEquals(extremeTimestamp, root.getLong("createdAtUtc"))

        val data = root.getJSONObject("data")
        assertEquals(
            setOf(
                "accounts",
                "categories",
                "openingBalances",
                "transactions",
                "initializationMarkers"
            ),
            data.keySet()
        )

        // Accounts
        val accounts = data.getJSONArray("accounts")
        assertEquals(2, accounts.length())
        val firstAccount = accounts.getJSONObject(0)
        assertEquals(
            setOf(
                "id",
                "name",
                "accountType",
                "currencyCode",
                "createdAtUtc",
                "updatedAtUtc",
                "archivedAtUtc"
            ),
            firstAccount.keySet()
        )
        assertEquals("المحفظة النقدية", firstAccount.getString("name"))
        assertTrue(firstAccount.isNull("archivedAtUtc"))
        assertEquals(3_000L, accounts.getJSONObject(1).getLong("archivedAtUtc"))

        // Categories
        val categories = data.getJSONArray("categories")
        assertEquals(2, categories.length())
        assertEquals(
            setOf("id", "name", "categoryType", "createdAtUtc", "updatedAtUtc", "archivedAtUtc"),
            categories.getJSONObject(0).keySet()
        )
        assertTrue(categories.getJSONObject(0).isNull("archivedAtUtc"))
        assertEquals(2_500L, categories.getJSONObject(1).getLong("archivedAtUtc"))

        // Opening balances
        val openingBalances = data.getJSONArray("openingBalances")
        assertEquals(1, openingBalances.length())
        assertEquals(
            setOf(
                "id",
                "accountId",
                "amountMinorUnits",
                "amountCurrencyCode",
                "effectiveAtUtc",
                "createdAtUtc"
            ),
            openingBalances.getJSONObject(0).keySet()
        )
        assertEquals(extremeMinorUnits, readExactLongFromJson(jsonText, "openingBalances", "amountMinorUnits"))

        // Transactions
        val transactions = data.getJSONArray("transactions")
        assertEquals(3, transactions.length())
        val expectedTxKeys = setOf(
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
        for (i in 0 until transactions.length()) {
            assertEquals(expectedTxKeys, transactions.getJSONObject(i).keySet())
        }

        val income = transactions.getJSONObject(0)
        assertEquals("Salary \"Q4\"\nLine 2", income.getString("note"))
        assertTrue(income.isNull("voidedAtUtc"))
        assertTrue(income.isNull("sourceAccountId"))
        assertTrue(income.isNull("sentAmountMinorUnits"))
        assertEquals("1.000000", income.get("reportingEgpPerUnit")) // String, not number

        val transfer = transactions.getJSONObject(1)
        assertTrue(transfer.isNull("note"))
        assertEquals(6_000L, transfer.getLong("voidedAtUtc"))
        assertTrue(transfer.isNull("amountMinorUnits"))
        assertEquals("0.02040816", transfer.get("transferRateToPerFrom")) // String, not number

        val fee = transactions.getJSONObject(2)
        assertEquals("tx-transfer", fee.getString("transferFeeForId"))
        assertEquals(6_000L, fee.getLong("voidedAtUtc"))

        // Initialization markers
        val markers = data.getJSONArray("initializationMarkers")
        assertEquals(1, markers.length())
        assertEquals(
            setOf("key", "completedAtUtc"),
            markers.getJSONObject(0).keySet()
        )
        assertEquals("starter_categories_seeded", markers.getJSONObject(0).getString("key"))
        assertEquals(500L, markers.getJSONObject(0).getLong("completedAtUtc"))
    }

    @Test
    fun writesEmptySnapshotWithEmptyArrays() {
        val envelope = BackupEnvelope(
            applicationId = BackupFormatConstants.APPLICATION_ID,
            backupFormatVersion = BackupFormatConstants.FORMAT_VERSION,
            minCompatibleBackupVersion = BackupFormatConstants.MIN_COMPATIBLE_VERSION,
            databaseSchemaVersion = 5,
            createdAtUtc = 123_456L,
            data = BackupDataSnapshot(
                accounts = emptyList(),
                categories = emptyList(),
                openingBalances = emptyList(),
                transactions = emptyList(),
                initializationMarkers = emptyList()
            )
        )

        val output = ByteArrayOutputStream()
        codec.write(envelope, output)
        val data = JSONObject(output.toString(Charsets.UTF_8.name())).getJSONObject("data")

        assertEquals(0, data.getJSONArray("accounts").length())
        assertEquals(0, data.getJSONArray("categories").length())
        assertEquals(0, data.getJSONArray("openingBalances").length())
        assertEquals(0, data.getJSONArray("transactions").length())
        assertEquals(0, data.getJSONArray("initializationMarkers").length())
    }

    private fun readExactLongFromJson(
        json: String,
        arrayKey: String,
        fieldKey: String
    ): Long {
        JsonReader(StringReader(json)).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                if (reader.nextName() == "data") {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        if (reader.nextName() == arrayKey) {
                            reader.beginArray()
                            reader.beginObject()
                            while (reader.hasNext()) {
                                if (reader.nextName() == fieldKey) {
                                    assertEquals(JsonToken.NUMBER, reader.peek())
                                    return reader.nextLong()
                                } else {
                                    reader.skipValue()
                                }
                            }
                            reader.endObject()
                            reader.endArray()
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endObject()
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
        }
        error("Field $arrayKey.$fieldKey not found")
    }

    private fun JSONObject.keySet(): Set<String> = keys().asSequence().toSet()

    private class TrackingByteArrayOutputStream : ByteArrayOutputStream() {
        var flushed = false
        var closed = false

        override fun flush() {
            flushed = true
            super.flush()
        }

        override fun close() {
            closed = true
            super.close()
        }
    }
}
