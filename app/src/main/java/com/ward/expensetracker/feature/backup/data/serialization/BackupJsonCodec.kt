package com.ward.expensetracker.feature.backup.data.serialization

import android.util.JsonWriter
import com.ward.expensetracker.feature.backup.domain.model.AccountBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.CategoryBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.InitializationMarkerBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.OpeningBalanceBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.TransactionBackupRecord
import com.ward.expensetracker.feature.backup.domain.repository.BackupSerializer
import java.io.OutputStream
import java.io.OutputStreamWriter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Streams a [BackupEnvelope] as UTF-8 JSON using the built-in [JsonWriter] without introducing
 * third-party JSON dependencies or buffering the full serialized document in memory.
 */
@Singleton
class BackupJsonCodec @Inject constructor() : BackupSerializer {

    override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
        val bufferedWriter = OutputStreamWriter(outputStream, Charsets.UTF_8).buffered()
        val writer = JsonWriter(bufferedWriter)

        writer.beginObject()
        writer.name(KEY_APPLICATION_ID).value(envelope.applicationId)
        writer.name(KEY_BACKUP_FORMAT_VERSION).value(envelope.backupFormatVersion.toLong())
        writer.name(KEY_MIN_COMPATIBLE_BACKUP_VERSION)
            .value(envelope.minCompatibleBackupVersion.toLong())
        writer.name(KEY_DATABASE_SCHEMA_VERSION).value(envelope.databaseSchemaVersion.toLong())
        writer.name(KEY_CREATED_AT_UTC).value(envelope.createdAtUtc)
        writer.name(KEY_DATA)
        writeDataSnapshot(writer, envelope.data)
        writer.endObject()

        // Flush without closing so the caller retains ownership of closing outputStream.
        writer.flush()
    }

    private fun writeDataSnapshot(writer: JsonWriter, data: BackupDataSnapshot) {
        writer.beginObject()

        writer.name(KEY_ACCOUNTS)
        writer.beginArray()
        data.accounts.forEach { writeAccount(writer, it) }
        writer.endArray()

        writer.name(KEY_CATEGORIES)
        writer.beginArray()
        data.categories.forEach { writeCategory(writer, it) }
        writer.endArray()

        writer.name(KEY_OPENING_BALANCES)
        writer.beginArray()
        data.openingBalances.forEach { writeOpeningBalance(writer, it) }
        writer.endArray()

        writer.name(KEY_TRANSACTIONS)
        writer.beginArray()
        data.transactions.forEach { writeTransaction(writer, it) }
        writer.endArray()

        writer.name(KEY_INITIALIZATION_MARKERS)
        writer.beginArray()
        data.initializationMarkers.forEach { writeInitializationMarker(writer, it) }
        writer.endArray()

        writer.endObject()
    }

    private fun writeAccount(writer: JsonWriter, record: AccountBackupRecord) {
        writer.beginObject()
        writer.name("id").value(record.id)
        writer.name("name").value(record.name)
        writer.name("accountType").value(record.accountType)
        writer.name("currencyCode").value(record.currencyCode)
        writer.name("createdAtUtc").value(record.createdAtUtc)
        writer.name("updatedAtUtc").value(record.updatedAtUtc)
        writer.writeNullableLong("archivedAtUtc", record.archivedAtUtc)
        writer.endObject()
    }

    private fun writeCategory(writer: JsonWriter, record: CategoryBackupRecord) {
        writer.beginObject()
        writer.name("id").value(record.id)
        writer.name("name").value(record.name)
        writer.name("categoryType").value(record.categoryType)
        writer.name("createdAtUtc").value(record.createdAtUtc)
        writer.name("updatedAtUtc").value(record.updatedAtUtc)
        writer.writeNullableLong("archivedAtUtc", record.archivedAtUtc)
        writer.endObject()
    }

    private fun writeOpeningBalance(writer: JsonWriter, record: OpeningBalanceBackupRecord) {
        writer.beginObject()
        writer.name("id").value(record.id)
        writer.name("accountId").value(record.accountId)
        writer.name("amountMinorUnits").value(record.amountMinorUnits)
        writer.name("amountCurrencyCode").value(record.amountCurrencyCode)
        writer.name("effectiveAtUtc").value(record.effectiveAtUtc)
        writer.name("createdAtUtc").value(record.createdAtUtc)
        writer.endObject()
    }

    private fun writeTransaction(writer: JsonWriter, record: TransactionBackupRecord) {
        writer.beginObject()
        writer.name("id").value(record.id)
        writer.name("transactionType").value(record.transactionType)
        writer.name("occurredAtUtc").value(record.occurredAtUtc)
        writer.name("createdAtUtc").value(record.createdAtUtc)
        writer.writeNullableString("note", record.note)
        writer.writeNullableLong("voidedAtUtc", record.voidedAtUtc)
        writer.writeNullableString("sourceAccountId", record.sourceAccountId)
        writer.writeNullableString("destinationAccountId", record.destinationAccountId)
        writer.writeNullableLong("amountMinorUnits", record.amountMinorUnits)
        writer.writeNullableString("amountCurrencyCode", record.amountCurrencyCode)
        writer.writeNullableString("categoryId", record.categoryId)
        writer.writeNullableString("reportingCurrencyCode", record.reportingCurrencyCode)
        writer.writeNullableString("reportingEgpPerUnit", record.reportingEgpPerUnit)
        writer.writeNullableLong("reportingRecordedAtUtc", record.reportingRecordedAtUtc)
        writer.writeNullableLong("sentAmountMinorUnits", record.sentAmountMinorUnits)
        writer.writeNullableString("sentCurrencyCode", record.sentCurrencyCode)
        writer.writeNullableLong("receivedAmountMinorUnits", record.receivedAmountMinorUnits)
        writer.writeNullableString("receivedCurrencyCode", record.receivedCurrencyCode)
        writer.writeNullableString(
            "transferRateFromCurrencyCode",
            record.transferRateFromCurrencyCode
        )
        writer.writeNullableString("transferRateToCurrencyCode", record.transferRateToCurrencyCode)
        writer.writeNullableString("transferRateToPerFrom", record.transferRateToPerFrom)
        writer.writeNullableLong("transferRateAppliedAtUtc", record.transferRateAppliedAtUtc)
        writer.writeNullableString("transferFeeForId", record.transferFeeForId)
        writer.endObject()
    }

    private fun writeInitializationMarker(
        writer: JsonWriter,
        record: InitializationMarkerBackupRecord
    ) {
        writer.beginObject()
        writer.name("key").value(record.key)
        writer.name("completedAtUtc").value(record.completedAtUtc)
        writer.endObject()
    }

    private fun JsonWriter.writeNullableString(name: String, value: String?) {
        name(name)
        if (value == null) {
            nullValue()
        } else {
            value(value)
        }
    }

    private fun JsonWriter.writeNullableLong(name: String, value: Long?) {
        name(name)
        if (value == null) {
            nullValue()
        } else {
            value(value)
        }
    }

    private companion object {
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
    }
}
