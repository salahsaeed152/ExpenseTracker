package com.ward.expensetracker.feature.backup.presentation.viewmodel

import android.net.Uri
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.feature.backup.data.saf.SafBackupExporter
import com.ward.expensetracker.feature.backup.data.saf.SafBackupFileGateway
import com.ward.expensetracker.feature.backup.data.saf.SafBackupImporter
import com.ward.expensetracker.feature.backup.data.saf.SafBackupInputGateway
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupExportError
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportError
import com.ward.expensetracker.feature.backup.domain.model.BackupImportPreview
import com.ward.expensetracker.feature.backup.domain.model.BackupImportWarning
import com.ward.expensetracker.feature.backup.domain.model.BackupParseException
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreError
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
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class BackupRestoreViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testUri: Uri = Uri.parse("content://com.android.providers.downloads.documents/document/42")

    private lateinit var backupRepository: FakeBackupRepository
    private lateinit var backupSerializer: FakeBackupSerializer
    private lateinit var backupParser: FakeBackupParser
    private lateinit var restoreRepository: FakeBackupRestoreRepository
    private var openOutputOverride: (() -> OutputStream?)? = null
    private var openInputOverride: (() -> InputStream?)? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        backupRepository = FakeBackupRepository()
        backupSerializer = FakeBackupSerializer()
        backupParser = FakeBackupParser()
        restoreRepository = FakeBackupRestoreRepository()
        openOutputOverride = null
        openInputOverride = null
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun suggestedExportFileNameUsesExpectedDatePattern() {
        val name = BackupExportFileNameFormatter.createSuggestedFileName(
            Instant.parse("2026-12-29T18:45:00Z")
        )
        assertEquals("ExpenseTracker_Backup_2026-12-29.json", name)
    }

    @Test
    fun exportSuccessTransitionsIdleToWaitingToExportingToSuccess() = runTest(testDispatcher) {
        val vm = createViewModel()
        assertTrue(vm.requestExport())
        assertEquals(BackupRestorePhase.WaitingForExportPicker, vm.uiState.value.phase)

        vm.onExportUriSelected(testUri)
        awaitPhase(vm) { it is BackupRestorePhase.ExportSuccess }

        val phase = vm.uiState.value.phase as BackupRestorePhase.ExportSuccess
        assertEquals(emptyEnvelope().data.recordCounts(), phase.recordCounts)
        assertFalse(vm.uiState.value.isBusy)
    }

    @Test
    fun exportFailureMapsStreamAndWriteErrorsWithoutFalseSuccess() = runTest(testDispatcher) {
        openOutputOverride = { null }
        val vm = createViewModel()
        assertTrue(vm.requestExport())
        vm.onExportUriSelected(testUri)
        awaitPhase(vm) { it is BackupRestorePhase.ExportFailure }
        assertEquals(
            BackupRestorePhase.ExportFailure(BackupExportError.StreamUnavailable),
            vm.uiState.value.phase
        )

        vm.dismissStatus()
        openOutputOverride = { ByteArrayOutputStream() }
        backupSerializer.error = IOException("disk full")
        assertTrue(vm.requestExport())
        vm.onExportUriSelected(testUri)
        awaitPhase(vm) { it is BackupRestorePhase.ExportFailure }
        assertEquals(
            BackupRestorePhase.ExportFailure(BackupExportError.WriteFailed),
            vm.uiState.value.phase
        )
    }

    @Test
    fun exportPickerCancellationReturnsToIdleWithoutError() = runTest(testDispatcher) {
        val vm = createViewModel()
        assertTrue(vm.requestExport())
        vm.onExportUriSelected(null)

        assertEquals(BackupRestorePhase.Idle, vm.uiState.value.phase)
        assertFalse(vm.uiState.value.isBusy)
    }

    @Test
    fun importSuccessCreatesPreviewWithWarningAndDisplayName() = runTest(testDispatcher) {
        val vm = createViewModel()
        assertTrue(vm.requestImport())
        assertEquals(BackupRestorePhase.WaitingForImportPicker, vm.uiState.value.phase)

        vm.onImportUriSelected(testUri, "ExpenseTracker_Backup_2026-12-29.json")
        awaitPhase(vm) { it is BackupRestorePhase.PreviewReady }

        val phase = vm.uiState.value.phase as BackupRestorePhase.PreviewReady
        assertEquals("ExpenseTracker_Backup_2026-12-29.json", phase.selectedFileName)
        assertEquals(
            listOf(BackupImportWarning.EmptyCategoriesWithoutStarterMarker),
            phase.importResult.preview.warnings
        )
        assertEquals(0, restoreRepository.restoreCalls)
    }

    @Test
    fun invalidImportResultShowsFailureAndDoesNotShowPreview() = runTest(testDispatcher) {
        backupParser.error = BackupParseException(BackupImportError.MalformedJson)
        val vm = createViewModel()
        assertTrue(vm.requestImport())
        vm.onImportUriSelected(testUri, "broken.json")
        awaitPhase(vm) { it is BackupRestorePhase.ImportFailure }

        assertEquals(
            BackupRestorePhase.ImportFailure(BackupImportError.MalformedJson),
            vm.uiState.value.phase
        )
        assertEquals(0, restoreRepository.restoreCalls)
    }

    @Test
    fun importPickerCancellationReturnsToIdleWithoutError() = runTest(testDispatcher) {
        val vm = createViewModel()
        assertTrue(vm.requestImport())
        vm.onImportUriSelected(null, null)

        assertEquals(BackupRestorePhase.Idle, vm.uiState.value.phase)
    }

    @Test
    fun restoreConfirmationCancelReturnsToPreviewWithoutCallingRestore() = runTest(testDispatcher) {
        val vm = createViewModel()
        assertTrue(vm.requestImport())
        vm.onImportUriSelected(testUri, "backup.json")
        awaitPhase(vm) { it is BackupRestorePhase.PreviewReady }

        vm.requestRestoreConfirmation()
        assertTrue(vm.uiState.value.phase is BackupRestorePhase.ConfirmingRestore)

        vm.dismissRestoreConfirmation()
        assertTrue(vm.uiState.value.phase is BackupRestorePhase.PreviewReady)
        assertEquals(0, restoreRepository.restoreCalls)
    }

    @Test
    fun confirmRestoreSuccessAndFailureAndDuplicateTapGuard() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        restoreRepository.gate = gate
        val vm = createViewModel()
        assertTrue(vm.requestImport())
        vm.onImportUriSelected(testUri, "backup.json")
        awaitPhase(vm) { it is BackupRestorePhase.PreviewReady }

        vm.requestRestoreConfirmation()
        vm.confirmRestore()
        vm.confirmRestore() // Duplicate tap ignored.
        assertTrue(vm.uiState.value.phase is BackupRestorePhase.Restoring)
        assertFalse(vm.requestExport()) // Concurrent export blocked.
        assertFalse(vm.requestImport()) // Concurrent import blocked.

        gate.complete(Unit)
        awaitPhase(vm) { it is BackupRestorePhase.RestoreSuccess }
        assertEquals(1, restoreRepository.restoreCalls)

        // Failure case
        vm.dismissStatus()
        restoreRepository.gate = null
        restoreRepository.resultOverride = BackupRestoreResult.Failure(
            BackupRestoreError.ConstraintViolation
        )
        assertTrue(vm.requestImport())
        vm.onImportUriSelected(testUri, "backup.json")
        awaitPhase(vm) { it is BackupRestorePhase.PreviewReady }
        vm.requestRestoreConfirmation()
        vm.confirmRestore()
        awaitPhase(vm) { it is BackupRestorePhase.RestoreFailure }
        assertEquals(
            BackupRestorePhase.RestoreFailure(BackupRestoreError.ConstraintViolation),
            vm.uiState.value.phase
        )
    }

    @Test
    fun duplicateAndConcurrentOperationsAreBlockedDuringExport() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        backupRepository.gate = gate
        val vm = createViewModel()

        assertTrue(vm.requestExport())
        assertFalse(vm.requestExport()) // Duplicate export picker blocked.
        assertFalse(vm.requestImport()) // Concurrent import picker blocked.

        vm.onExportUriSelected(testUri)
        assertEquals(BackupRestorePhase.Exporting, vm.uiState.value.phase)
        assertFalse(vm.requestExport())
        assertFalse(vm.requestImport())

        gate.complete(Unit)
        awaitPhase(vm) { it is BackupRestorePhase.ExportSuccess }
    }

    @Test
    fun cancellationDuringExportImportAndRestoreResetsToIdleWithoutError() = runTest(testDispatcher) {
        // Export cancellation
        backupRepository.error = CancellationException("cancelled")
        val exportVm = createViewModel()
        assertTrue(exportVm.requestExport())
        exportVm.onExportUriSelected(testUri)
        awaitPhase(exportVm) { it is BackupRestorePhase.Idle }
        assertEquals(BackupRestorePhase.Idle, exportVm.uiState.value.phase)

        // Import cancellation
        backupRepository.error = null
        backupParser.error = CancellationException("cancelled")
        val importVm = createViewModel()
        assertTrue(importVm.requestImport())
        importVm.onImportUriSelected(testUri, "backup.json")
        awaitPhase(importVm) { it is BackupRestorePhase.Idle }
        assertEquals(BackupRestorePhase.Idle, importVm.uiState.value.phase)

        // Restore cancellation
        backupParser.error = null
        restoreRepository.error = CancellationException("cancelled")
        val restoreVm = createViewModel()
        assertTrue(restoreVm.requestImport())
        restoreVm.onImportUriSelected(testUri, "backup.json")
        awaitPhase(restoreVm) { it is BackupRestorePhase.PreviewReady }
        restoreVm.requestRestoreConfirmation()
        restoreVm.confirmRestore()
        awaitPhase(restoreVm) { it is BackupRestorePhase.Idle }
        assertEquals(BackupRestorePhase.Idle, restoreVm.uiState.value.phase)
    }

    private suspend fun awaitPhase(
        viewModel: BackupRestoreViewModel,
        predicate: (BackupRestorePhase) -> Boolean
    ) {
        val deadlineNanos = System.nanoTime() + 5_000_000_000L
        while (!predicate(viewModel.uiState.value.phase)) {
            testDispatcher.scheduler.runCurrent()
            if (predicate(viewModel.uiState.value.phase)) return
            if (System.nanoTime() > deadlineNanos) {
                throw AssertionError("Timed out waiting for expected phase; last=${viewModel.uiState.value.phase}")
            }
            Thread.sleep(10L)
        }
    }

    private fun createViewModel(): BackupRestoreViewModel {
        val exporter = SafBackupExporter(
            exportBackupUseCase = ExportBackupUseCase(backupRepository, backupSerializer),
            safBackupFileGateway = SafBackupFileGateway {
                if (openOutputOverride != null) openOutputOverride!!.invoke() else ByteArrayOutputStream()
            }
        )
        val importer = SafBackupImporter(
            safBackupInputGateway = SafBackupInputGateway(
                openInputStream = {
                    if (openInputOverride != null) {
                        openInputOverride!!.invoke()
                    } else {
                        ByteArrayInputStream("{}".toByteArray(Charsets.UTF_8))
                    }
                }
            ),
            backupParser = backupParser,
            backupSnapshotValidator = BackupSnapshotValidator(CalculateAccountBalancesUseCase())
        )
        return BackupRestoreViewModel(
            safBackupExporter = exporter,
            safBackupImporter = importer,
            restoreBackupUseCase = RestoreBackupUseCase(restoreRepository)
        )
    }

    private fun emptyEnvelope(): BackupEnvelope = BackupEnvelope(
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

    private inner class FakeBackupRepository : BackupRepository {
        var gate: CompletableDeferred<Unit>? = null
        var error: Throwable? = null

        override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope {
            gate?.await()
            error?.let { throw it }
            return emptyEnvelope().copy(createdAtUtc = createdAtUtc)
        }
    }

    private class FakeBackupSerializer : BackupSerializer {
        var error: Throwable? = null
        override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
            error?.let { throw it }
            outputStream.write("{}".toByteArray(Charsets.UTF_8))
        }
    }

    private inner class FakeBackupParser : BackupParser {
        var error: Throwable? = null
        override fun parse(inputStream: InputStream): ParsedBackup {
            error?.let { throw it }
            return ParsedBackup(envelope = emptyEnvelope(), hasUnknownKeys = false)
        }
    }

    private class FakeBackupRestoreRepository : BackupRestoreRepository {
        var gate: CompletableDeferred<Unit>? = null
        var error: Throwable? = null
        var resultOverride: BackupRestoreResult? = null
        var restoreCalls: Int = 0

        override suspend fun restore(preview: BackupImportPreview): BackupRestoreResult {
            restoreCalls++
            gate?.await()
            error?.let { throw it }
            return resultOverride ?: BackupRestoreResult.Success(
                recordCounts = preview.recordCounts,
                createdAtUtc = preview.createdAtUtc
            )
        }
    }
}
