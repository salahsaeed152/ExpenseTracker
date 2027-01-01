package com.ward.expensetracker.feature.backup.presentation.viewmodel

import android.net.Uri
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.InMemoryDataSpaceMetaStore
import com.ward.expensetracker.core.dataspace.LegacyDatabaseMigrator
import com.ward.expensetracker.core.dataspace.LocalDataSpaceId
import com.ward.expensetracker.core.dataspace.LocalDataSpaceManager
import com.ward.expensetracker.core.session.SessionRestoreCoordinator
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.feature.backup.data.saf.SafBackupExporter
import com.ward.expensetracker.feature.backup.data.saf.SafBackupFileGateway
import com.ward.expensetracker.feature.backup.data.saf.SafBackupImporter
import com.ward.expensetracker.feature.backup.data.saf.SafBackupInputGateway
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportPreview
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreResult
import com.ward.expensetracker.feature.backup.domain.model.ParsedBackup
import com.ward.expensetracker.feature.backup.domain.repository.BackupParser
import com.ward.expensetracker.feature.backup.domain.repository.BackupRepository
import com.ward.expensetracker.feature.backup.domain.repository.BackupRestoreRepository
import com.ward.expensetracker.feature.backup.domain.repository.BackupSerializer
import com.ward.expensetracker.feature.backup.domain.usecase.ExportBackupUseCase
import com.ward.expensetracker.feature.backup.domain.usecase.RestoreBackupUseCase
import com.ward.expensetracker.feature.backup.domain.validation.BackupSnapshotValidator
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class BackupRestoreViewModelDataSpaceIsolationTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testUri: Uri = Uri.parse("content://com.android.providers.downloads.documents/document/77")

    private lateinit var dataSpaceManager: LocalDataSpaceManager
    private lateinit var restoreRepository: CountingBackupRestoreRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = RuntimeEnvironment.getApplication()
        val metaStore = InMemoryDataSpaceMetaStore()
        dataSpaceManager = LocalDataSpaceManager(
            context = context,
            metaStore = metaStore,
            legacyDatabaseMigrator = LegacyDatabaseMigrator(context, metaStore),
            sessionRestoreCoordinator = SessionRestoreCoordinator(),
            databaseOpener = { dbName -> ExpenseTrackerDatabase.create(context, dbName) }
        )
        restoreRepository = CountingBackupRestoreRepository()
    }

    @After
    fun tearDown() = runBlocking {
        dataSpaceManager.closeActiveSpace()
        val context = RuntimeEnvironment.getApplication()
        context.getDatabasePath(ExpenseTrackerDatabase.LEGACY_DATABASE_NAME).parentFile
            ?.listFiles()
            ?.filter { it.name.startsWith("expense_tracker") }
            ?.forEach { it.delete() }
        Dispatchers.resetMain()
    }

    @Test
    fun `switching active space clears pending backup preview and confirmation before restore can execute`() = runTest(testDispatcher) {
        dataSpaceManager.switchToSpace(LocalDataSpaceId.Account("uid-a")) { "uid-a" }
        val viewModel = createViewModel(dataSpaceManager)

        // Prepare restore preview & confirmation dialog while in Account A
        assertTrue(viewModel.requestImport())
        viewModel.onImportUriSelected(testUri, "a_backup.json")
        awaitPhase(viewModel) { it is BackupRestorePhase.PreviewReady }

        val previewPhase = viewModel.uiState.value.phase as BackupRestorePhase.PreviewReady
        assertEquals(LocalDataSpaceId.Account("uid-a"), previewPhase.sourceSpaceId)

        viewModel.requestRestoreConfirmation()
        assertTrue(viewModel.uiState.value.phase is BackupRestorePhase.ConfirmingRestore)

        // Switch data space to Account B (or Guest)
        dataSpaceManager.switchToSpace(LocalDataSpaceId.Account("uid-b")) { "uid-b" }
        awaitPhase(viewModel) { it is BackupRestorePhase.Idle }

        // Stale confirmRestore cannot trigger RestoreBackupUseCase
        viewModel.confirmRestore()
        testDispatcher.scheduler.runCurrent()
        assertEquals(0, restoreRepository.restoreCalls)
        assertEquals(BackupRestorePhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `confirmRestore executes normally when active space and generation match preview`() = runTest(testDispatcher) {
        dataSpaceManager.switchToSpace(LocalDataSpaceId.Account("uid-a")) { "uid-a" }
        val viewModel = createViewModel(dataSpaceManager)

        assertTrue(viewModel.requestImport())
        viewModel.onImportUriSelected(testUri, "a_backup.json")
        awaitPhase(viewModel) { it is BackupRestorePhase.PreviewReady }

        viewModel.requestRestoreConfirmation()
        assertTrue(viewModel.uiState.value.phase is BackupRestorePhase.ConfirmingRestore)

        viewModel.confirmRestore()
        awaitPhase(viewModel) { it is BackupRestorePhase.RestoreSuccess }
        assertEquals(1, restoreRepository.restoreCalls)
    }

    private suspend fun awaitPhase(
        viewModel: BackupRestoreViewModel,
        predicate: (BackupRestorePhase) -> Boolean
    ) {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (!predicate(viewModel.uiState.value.phase)) {
            testDispatcher.scheduler.runCurrent()
            if (predicate(viewModel.uiState.value.phase)) return
            if (System.nanoTime() > deadline) {
                throw AssertionError("Timed out awaiting phase; current=${viewModel.uiState.value.phase}")
            }
            Thread.sleep(10L)
        }
    }

    private fun createViewModel(manager: LocalDataSpaceManager): BackupRestoreViewModel {
        val emptyEnvelope = BackupEnvelope(
            applicationId = BackupFormatConstants.APPLICATION_ID,
            backupFormatVersion = BackupFormatConstants.FORMAT_VERSION,
            minCompatibleBackupVersion = BackupFormatConstants.MIN_COMPATIBLE_VERSION,
            databaseSchemaVersion = BackupFormatConstants.SUPPORTED_DATABASE_SCHEMA_VERSION,
            createdAtUtc = 1_798_556_789_000L,
            data = BackupDataSnapshot(
                accounts = emptyList(),
                categories = emptyList(),
                openingBalances = emptyList(),
                transactions = emptyList(),
                initializationMarkers = emptyList()
            )
        )
        val exporter = SafBackupExporter(
            exportBackupUseCase = ExportBackupUseCase(
                object : BackupRepository {
                    override suspend fun readSnapshot(createdAtUtc: Long) = emptyEnvelope
                },
                object : BackupSerializer {
                    override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
                        outputStream.write("{}".toByteArray())
                    }
                }
            ),
            safBackupFileGateway = SafBackupFileGateway { ByteArrayOutputStream() }
        )
        val importer = SafBackupImporter(
            safBackupInputGateway = SafBackupInputGateway(
                openInputStream = { ByteArrayInputStream("{}".toByteArray()) }
            ),
            backupParser = object : BackupParser {
                override fun parse(inputStream: InputStream): ParsedBackup = ParsedBackup(emptyEnvelope, false)
            },
            backupSnapshotValidator = BackupSnapshotValidator(CalculateAccountBalancesUseCase())
        )
        return BackupRestoreViewModel(
            safBackupExporter = exporter,
            safBackupImporter = importer,
            restoreBackupUseCase = RestoreBackupUseCase(restoreRepository),
            dataSpaceManager = manager
        )
    }

    private class CountingBackupRestoreRepository : BackupRestoreRepository {
        var restoreCalls: Int = 0

        override suspend fun restore(preview: BackupImportPreview): BackupRestoreResult {
            restoreCalls++
            return BackupRestoreResult.Success(
                recordCounts = preview.recordCounts,
                createdAtUtc = preview.createdAtUtc
            )
        }
    }
}
