package com.ward.expensetracker.feature.backup.data.saf

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.backup.data.local.RoomBackupRepository
import com.ward.expensetracker.feature.backup.data.serialization.BackupJsonParser
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportError
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupImportWarning
import com.ward.expensetracker.feature.backup.domain.validation.BackupSnapshotValidator
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class SafBackupImporterTest {

    private val testUri: Uri =
        Uri.parse("content://com.android.providers.downloads.documents/document/77")
    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var backupRepository: RoomBackupRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        backupRepository = RoomBackupRepository(TestDataSpaceFactory.forDatabase(database))
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun enforcesCentralizedFiftyMegabyteLimit() {
        assertEquals(50L * 1024L * 1024L, BackupFormatConstants.MAX_BACKUP_FILE_SIZE_BYTES)
    }

    @Test
    fun preparesPreviewWithWarningAndZeroDatabaseMutationOnValidAndInvalidInputs() = runBlocking {
        database.accountDao().insert(
            AccountEntity(
                id = "existing-acc",
                name = "Existing",
                accountType = "CASH",
                currencyCode = "EGP",
                createdAtUtc = 1L,
                updatedAtUtc = 1L,
                archivedAtUtc = null
            )
        )
        val baseline = backupRepository.readSnapshot(createdAtUtc = 999L)

        val validNoMarkerJson = """
            {
              "applicationId": "com.ward.expensetracker",
              "backupFormatVersion": 1,
              "minCompatibleBackupVersion": 1,
              "databaseSchemaVersion": 5,
              "createdAtUtc": 5000,
              "data": {
                "accounts": [],
                "categories": [],
                "openingBalances": [],
                "transactions": [],
                "initializationMarkers": []
              }
            }
        """.trimIndent()
        val okImporter = SafBackupImporter(
            safBackupInputGateway = SafBackupInputGateway(
                openInputStream = { ByteArrayInputStream(validNoMarkerJson.toByteArray(Charsets.UTF_8)) }
            ),
            backupParser = BackupJsonParser(),
            backupSnapshotValidator = BackupSnapshotValidator(CalculateAccountBalancesUseCase())
        )

        val ready = okImporter.prepareImport(testUri)
        assertTrue(ready is BackupImportResult.Ready)
        assertEquals(
            listOf(BackupImportWarning.EmptyCategoriesWithoutStarterMarker),
            (ready as BackupImportResult.Ready).preview.warnings
        )
        assertEquals(baseline, backupRepository.readSnapshot(createdAtUtc = 999L))

        val badJson = "{broken"
        val badImporter = SafBackupImporter(
            safBackupInputGateway = SafBackupInputGateway(
                openInputStream = { ByteArrayInputStream(badJson.toByteArray(Charsets.UTF_8)) }
            ),
            backupParser = BackupJsonParser(),
            backupSnapshotValidator = BackupSnapshotValidator(CalculateAccountBalancesUseCase())
        )
        assertEquals(
            BackupImportResult.Failure(BackupImportError.MalformedJson),
            badImporter.prepareImport(testUri)
        )
        assertEquals(baseline, backupRepository.readSnapshot(createdAtUtc = 999L))
    }

    @Test
    fun rejectsOversizedInputWhileStreamingAndClosesStream() = runBlocking {
        val oversized = ByteArray(128) { ' '.code.toByte() }
        val stream = TrackingInputStream(oversized)
        val importer = SafBackupImporter(
            safBackupInputGateway = SafBackupInputGateway(
                openInputStream = { stream },
                maxFileSizeBytes = 64L
            ),
            backupParser = BackupJsonParser(),
            backupSnapshotValidator = BackupSnapshotValidator(CalculateAccountBalancesUseCase())
        )

        val result = importer.prepareImport(testUri)

        assertEquals(BackupImportResult.Failure(BackupImportError.FileTooLarge), result)
        assertTrue(stream.closed)
    }

    @Test
    fun enforcesUnknownKeyOrderIndependenceEndToEnd() = runBlocking {
        val unknownBeforeVersion = { formatVersion: Int ->
            """
                {
                  "futureField": 123,
                  "applicationId": "com.ward.expensetracker",
                  "data": {
                    "accounts": [],
                    "categories": [],
                    "openingBalances": [],
                    "transactions": [],
                    "initializationMarkers": []
                  },
                  "createdAtUtc": 5000,
                  "databaseSchemaVersion": 5,
                  "minCompatibleBackupVersion": 1,
                  "backupFormatVersion": $formatVersion
                }
            """.trimIndent()
        }

        val v1Importer = SafBackupImporter(
            safBackupInputGateway = SafBackupInputGateway(
                openInputStream = { ByteArrayInputStream(unknownBeforeVersion(1).toByteArray(Charsets.UTF_8)) }
            ),
            backupParser = BackupJsonParser(),
            backupSnapshotValidator = BackupSnapshotValidator(CalculateAccountBalancesUseCase())
        )
        assertEquals(
            BackupImportResult.Failure(BackupImportError.UnknownJsonKey),
            v1Importer.prepareImport(testUri)
        )

        val v2Importer = SafBackupImporter(
            safBackupInputGateway = SafBackupInputGateway(
                openInputStream = { ByteArrayInputStream(unknownBeforeVersion(2).toByteArray(Charsets.UTF_8)) }
            ),
            backupParser = BackupJsonParser(),
            backupSnapshotValidator = BackupSnapshotValidator(CalculateAccountBalancesUseCase())
        )
        assertTrue(v2Importer.prepareImport(testUri) is BackupImportResult.Ready)
    }

    @Test
    fun gatewayNeverDeletesUriOrCreatesTempFilesAndHandlesLifecycleErrors() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val cacheBefore = context.cacheDir.listFiles()?.toSet().orEmpty()
        val filesBefore = context.filesDir.listFiles()?.toSet().orEmpty()
        val authority = "com.ward.expensetracker.test.saf.import"
        val backupFile = File.createTempFile("import-check-", ".json", context.cacheDir)
        try {
            backupFile.writeText("{invalid", Charsets.UTF_8)
            val provider = registerProvider(context, authority, backupFile)
            val uri = Uri.parse("content://$authority/document/1")
            val importer = SafBackupImporter(
                safBackupInputGateway = SafBackupInputGateway(context),
                backupParser = BackupJsonParser(),
                backupSnapshotValidator = BackupSnapshotValidator(CalculateAccountBalancesUseCase())
            )

            val result = importer.prepareImport(uri)

            assertEquals(BackupImportResult.Failure(BackupImportError.MalformedJson), result)
            assertEquals(0, provider.deleteCalls)
            assertTrue(backupFile.exists())
        } finally {
            backupFile.delete()
        }
        assertEquals(cacheBefore, context.cacheDir.listFiles()?.toSet().orEmpty())
        assertEquals(filesBefore, context.filesDir.listFiles()?.toSet().orEmpty())

        // Null & throwing open
        assertEquals(
            BackupImportResult.Failure(BackupImportError.StreamUnavailable),
            SafBackupInputGateway(openInputStream = { null }).read(testUri) {
                error("should not run")
            }
        )
        assertEquals(
            BackupImportResult.Failure(BackupImportError.StreamUnavailable),
            SafBackupInputGateway(openInputStream = { throw SecurityException("denied") }).read(testUri) {
                error("should not run")
            }
        )

        // Close IOException does not mask primary error
        val closeFailStream = TrackingInputStream("{}".toByteArray(), throwOnClose = true)
        val preserved = SafBackupInputGateway(openInputStream = { closeFailStream }).read(testUri) {
            BackupImportResult.Failure(BackupImportError.MalformedJson)
        }
        assertEquals(BackupImportResult.Failure(BackupImportError.MalformedJson), preserved)
        assertTrue(closeFailStream.closed)

        // CancellationException propagates and closes stream
        val cancelStream = TrackingInputStream("{}".toByteArray())
        var cancelled = false
        try {
            SafBackupInputGateway(openInputStream = { cancelStream }).read(testUri) {
                throw CancellationException("cancelled")
            }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertTrue(cancelStream.closed)
    }

    private fun registerProvider(
        context: Context,
        authority: String,
        file: File
    ): TrackingReadProvider {
        val provider = TrackingReadProvider(file)
        provider.attachInfo(
            context,
            ProviderInfo().apply {
                this.authority = authority
                exported = false
            }
        )
        ShadowContentResolver.registerProviderInternal(authority, provider)
        return provider
    }

    private class TrackingInputStream(
        bytes: ByteArray,
        private val throwOnClose: Boolean = false
    ) : ByteArrayInputStream(bytes) {
        var closed = false
        override fun close() {
            closed = true
            if (throwOnClose) throw IOException("close error")
            super.close()
        }
    }

    private class TrackingReadProvider(
        private val backingFile: File
    ) : ContentProvider() {
        var deleteCalls = 0

        override fun onCreate(): Boolean = true

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(backingFile, ParcelFileDescriptor.parseMode(mode))

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            deleteCalls++
            return if (backingFile.delete()) 1 else 0
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? = null

        override fun getType(uri: Uri): String = "application/json"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0
    }
}
