package com.ward.expensetracker.feature.backup.data.saf

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.ward.expensetracker.feature.backup.domain.model.BackupExportError
import com.ward.expensetracker.feature.backup.domain.model.BackupExportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupRecordCounts
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class SafBackupFileGatewayTest {

    private val testUri: Uri =
        Uri.parse("content://com.android.providers.downloads.documents/document/42")
    private val sampleSuccess = BackupExportResult.Success(
        recordCounts = BackupRecordCounts(1, 2, 1, 3, 1),
        createdAtUtc = 1_000L
    )

    @Test
    fun writesFlushesClosesAndDoesNotCreateTempFilesOnSuccess() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val cacheBefore = context.cacheDir.listFiles()?.toSet().orEmpty()
        val filesBefore = context.filesDir.listFiles()?.toSet().orEmpty()
        val stream = RecordingOutputStream()

        val gateway = SafBackupFileGateway(openOutputStream = { stream })

        val result = gateway.write(testUri) { out ->
            out.write("{\"ok\":true}".toByteArray(Charsets.UTF_8))
            sampleSuccess
        }

        assertEquals(sampleSuccess, result)
        assertEquals("{\"ok\":true}", stream.toString(Charsets.UTF_8.name()))
        assertTrue(stream.flushed)
        assertTrue(stream.closed)
        assertEquals(cacheBefore, context.cacheDir.listFiles()?.toSet().orEmpty())
        assertEquals(filesBefore, context.filesDir.listFiles()?.toSet().orEmpty())
    }

    @Test
    fun returnsStreamUnavailableWhenOpenReturnsNull() = runBlocking {
        val gateway = SafBackupFileGateway(openOutputStream = { null })

        val result = gateway.write(testUri) { sampleSuccess }

        assertEquals(BackupExportResult.Failure(BackupExportError.StreamUnavailable), result)
    }

    @Test
    fun returnsStreamUnavailableWhenOpenThrows() = runBlocking {
        val gateway = SafBackupFileGateway(
            openOutputStream = { throw SecurityException("denied") }
        )

        val result = gateway.write(testUri) { sampleSuccess }

        assertEquals(BackupExportResult.Failure(BackupExportError.StreamUnavailable), result)
    }

    @Test
    fun failureAfterOpeningPreservesDestinationAndClosesWithoutFlush() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val authority = "com.ward.expensetracker.test.saf.failure"
        val existingFile = File.createTempFile("existing-backup-", ".json", context.cacheDir)
        try {
            existingFile.writeText("{\"existing\":true}", Charsets.UTF_8)
            val provider = registerTrackingProvider(context, authority, existingFile)
            val uri = Uri.parse("content://$authority/document/1")

            val gateway = SafBackupFileGateway(context)
            val result = gateway.write(uri) {
                BackupExportResult.Failure(BackupExportError.WriteFailed)
            }

            assertEquals(BackupExportResult.Failure(BackupExportError.WriteFailed), result)
            assertEquals("Stream must have been opened via ContentResolver", 1, provider.openCalls)
            assertEquals("Document must never be deleted on failure", 0, provider.deleteCalls)
            assertTrue("Existing document file must still exist", existingFile.exists())
        } finally {
            existingFile.delete()
        }
    }

    @Test
    fun cancellationAfterOpeningPreservesDestinationAndRethrows() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val authority = "com.ward.expensetracker.test.saf.cancel"
        val existingFile = File.createTempFile("existing-cancel-", ".json", context.cacheDir)
        try {
            existingFile.writeText("{\"existing\":true}", Charsets.UTF_8)
            val provider = registerTrackingProvider(context, authority, existingFile)
            val uri = Uri.parse("content://$authority/document/2")

            val gateway = SafBackupFileGateway(context)
            var caughtCancellation = false
            try {
                gateway.write(uri) {
                    throw CancellationException("cancelled")
                }
            } catch (_: CancellationException) {
                caughtCancellation = true
            }

            assertTrue(caughtCancellation)
            assertEquals("Stream must have been opened via ContentResolver", 1, provider.openCalls)
            assertEquals("Document must never be deleted on cancellation", 0, provider.deleteCalls)
            assertTrue("Existing document file must still exist", existingFile.exists())
        } finally {
            existingFile.delete()
        }
    }

    @Test
    fun writeBlockFailureSkipsFlushAndClosesStream() = runBlocking {
        val stream = RecordingOutputStream()
        val gateway = SafBackupFileGateway(openOutputStream = { stream })

        val result = gateway.write(testUri) {
            BackupExportResult.Failure(BackupExportError.WriteFailed)
        }

        assertEquals(BackupExportResult.Failure(BackupExportError.WriteFailed), result)
        assertFalse("Should not flush a failed export", stream.flushed)
        assertTrue(stream.closed)
    }

    @Test
    fun mapsFlushIoExceptionToWriteFailedAndClosesStream() = runBlocking {
        val stream = RecordingOutputStream(throwOnFlush = true)
        val gateway = SafBackupFileGateway(openOutputStream = { stream })

        val result = gateway.write(testUri) { sampleSuccess }

        assertEquals(BackupExportResult.Failure(BackupExportError.WriteFailed), result)
        assertTrue(stream.flushed)
        assertTrue(stream.closed)
    }

    @Test
    fun mapsCloseIoExceptionToWriteFailed() = runBlocking {
        val stream = RecordingOutputStream(throwOnClose = true)
        val gateway = SafBackupFileGateway(openOutputStream = { stream })

        val result = gateway.write(testUri) { sampleSuccess }

        assertEquals(BackupExportResult.Failure(BackupExportError.WriteFailed), result)
        assertTrue(stream.flushed)
        assertTrue(stream.closed)
    }

    @Test
    fun mapsWriteIoExceptionToWriteFailedWithoutMaskingWhenCloseThrows() = runBlocking {
        val stream = RecordingOutputStream(throwOnClose = true)
        val gateway = SafBackupFileGateway(openOutputStream = { stream })

        val result = gateway.write(testUri) {
            throw IOException("disk full")
        }

        assertEquals(BackupExportResult.Failure(BackupExportError.WriteFailed), result)
        assertTrue(stream.closed)
    }

    @Test
    fun closeCancellationRethrowsOnSuccessAndDoesNotMaskPrimaryFailure() = runBlocking {
        val successStream = RecordingOutputStream(closeException = CancellationException("close cancel"))
        val successGateway = SafBackupFileGateway(openOutputStream = { successStream })
        var caughtCloseCancel = false
        try {
            successGateway.write(testUri) { sampleSuccess }
        } catch (_: CancellationException) {
            caughtCloseCancel = true
        }
        assertTrue(caughtCloseCancel)
        assertTrue(successStream.closed)

        val failureStream = RecordingOutputStream(closeException = CancellationException("close cancel"))
        val failureGateway = SafBackupFileGateway(openOutputStream = { failureStream })
        val result = failureGateway.write(testUri) {
            throw IOException("primary write failure")
        }
        assertEquals(BackupExportResult.Failure(BackupExportError.WriteFailed), result)
        assertTrue(failureStream.closed)
    }

    @Test
    fun rethrowsCancellationFromOpenAndWriteBlock() = runBlocking {
        val openCancelGateway = SafBackupFileGateway(
            openOutputStream = { throw CancellationException("open cancelled") }
        )
        var openCancelled = false
        try {
            openCancelGateway.write(testUri) { sampleSuccess }
        } catch (_: CancellationException) {
            openCancelled = true
        }
        assertTrue(openCancelled)

        val stream = RecordingOutputStream()
        val writeCancelGateway = SafBackupFileGateway(openOutputStream = { stream })
        var writeCancelled = false
        try {
            writeCancelGateway.write(testUri) {
                throw CancellationException("write cancelled")
            }
        } catch (_: CancellationException) {
            writeCancelled = true
        }
        assertTrue(writeCancelled)
        assertTrue(stream.closed)
    }

    private class RecordingOutputStream(
        private val throwOnFlush: Boolean = false,
        private val throwOnClose: Boolean = false,
        private val closeException: Exception? = null
    ) : ByteArrayOutputStream() {
        var flushed = false
        var closed = false

        override fun flush() {
            flushed = true
            if (throwOnFlush) throw IOException("flush error")
            super.flush()
        }

        override fun close() {
            closed = true
            if (closeException != null) throw closeException
            if (throwOnClose) throw IOException("close error")
            super.close()
        }
    }

    private fun registerTrackingProvider(
        context: android.content.Context,
        authority: String,
        backingFile: File
    ): TrackingDocumentProvider {
        val provider = TrackingDocumentProvider(backingFile)
        val info = ProviderInfo().apply {
            this.authority = authority
            exported = false
        }
        provider.attachInfo(context, info)
        ShadowContentResolver.registerProviderInternal(authority, provider)
        return provider
    }

    private class TrackingDocumentProvider(
        private val backingFile: File
    ) : ContentProvider() {
        var openCalls = 0
        var deleteCalls = 0

        override fun onCreate(): Boolean = true

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            openCalls++
            val flags = ParcelFileDescriptor.parseMode(mode)
            return ParcelFileDescriptor.open(backingFile, flags)
        }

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
