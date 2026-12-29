package com.ward.expensetracker.feature.backup.data.saf

import android.net.Uri
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupExportError
import com.ward.expensetracker.feature.backup.domain.model.BackupExportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupRecordCounts
import com.ward.expensetracker.feature.backup.domain.repository.BackupRepository
import com.ward.expensetracker.feature.backup.domain.repository.BackupSerializer
import com.ward.expensetracker.feature.backup.domain.usecase.ExportBackupUseCase
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class SafBackupExporterTest {

    private val testUri: Uri =
        Uri.parse("content://com.android.providers.downloads.documents/document/99")
    private val fixedInstant = Instant.parse("2026-12-29T16:00:00Z")
    private val sampleEnvelope = BackupEnvelope(
        applicationId = BackupFormatConstants.APPLICATION_ID,
        backupFormatVersion = BackupFormatConstants.FORMAT_VERSION,
        minCompatibleBackupVersion = BackupFormatConstants.MIN_COMPATIBLE_VERSION,
        databaseSchemaVersion = 5,
        createdAtUtc = fixedInstant.toEpochMilli(),
        data = BackupDataSnapshot(
            accounts = emptyList(),
            categories = emptyList(),
            openingBalances = emptyList(),
            transactions = emptyList(),
            initializationMarkers = emptyList()
        )
    )

    @Test
    fun snapshotFailureReturnsErrorWithoutOpeningDestinationUri() = runBlocking {
        var openCount = 0
        var serializerCalled = false
        val exporter = SafBackupExporter(
            exportBackupUseCase = ExportBackupUseCase(
                backupRepository = object : BackupRepository {
                    override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope {
                        throw IllegalStateException("database read error")
                    }
                },
                backupSerializer = object : BackupSerializer {
                    override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
                        serializerCalled = true
                    }
                }
            ),
            safBackupFileGateway = SafBackupFileGateway(
                openOutputStream = {
                    openCount++
                    ByteArrayOutputStream()
                }
            )
        )

        val result = exporter.exportToUri(testUri, fixedInstant)

        assertEquals(BackupExportResult.Failure(BackupExportError.SnapshotReadFailed), result)
        assertEquals("Destination URI must not be opened on snapshot failure", 0, openCount)
        assertTrue(!serializerCalled)
    }

    @Test
    fun snapshotCancellationPropagatesWithoutOpeningDestinationUri() = runBlocking {
        var openCount = 0
        val exporter = SafBackupExporter(
            exportBackupUseCase = ExportBackupUseCase(
                backupRepository = object : BackupRepository {
                    override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope {
                        throw CancellationException("snapshot cancelled")
                    }
                },
                backupSerializer = object : BackupSerializer {
                    override fun write(envelope: BackupEnvelope, outputStream: OutputStream) = Unit
                }
            ),
            safBackupFileGateway = SafBackupFileGateway(
                openOutputStream = {
                    openCount++
                    ByteArrayOutputStream()
                }
            )
        )

        var caughtCancellation = false
        try {
            exporter.exportToUri(testUri, fixedInstant)
        } catch (_: CancellationException) {
            caughtCancellation = true
        }

        assertTrue(caughtCancellation)
        assertEquals("Destination URI must not be opened on snapshot cancellation", 0, openCount)
    }

    @Test
    fun readsSnapshotOnceBeforeOpeningSerializingFlushingAndClosingStream() = runBlocking {
        val events = mutableListOf<String>()
        var snapshotReads = 0
        val stream = object : ByteArrayOutputStream() {
            override fun flush() {
                events.add("flush")
                super.flush()
            }

            override fun close() {
                events.add("close")
                super.close()
            }
        }
        val exporter = SafBackupExporter(
            exportBackupUseCase = ExportBackupUseCase(
                backupRepository = object : BackupRepository {
                    override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope {
                        snapshotReads++
                        events.add("readSnapshot")
                        return sampleEnvelope
                    }
                },
                backupSerializer = object : BackupSerializer {
                    override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
                        events.add("write")
                        outputStream.write("{}".toByteArray(Charsets.UTF_8))
                    }
                }
            ),
            safBackupFileGateway = SafBackupFileGateway(
                openOutputStream = {
                    events.add("openOutputStream")
                    stream
                }
            )
        )

        val result = exporter.exportToUri(testUri, fixedInstant)

        assertEquals(1, snapshotReads)
        assertEquals(
            listOf("readSnapshot", "openOutputStream", "write", "flush", "close"),
            events
        )
        assertEquals(
            BackupExportResult.Success(
                recordCounts = BackupRecordCounts(0, 0, 0, 0, 0),
                createdAtUtc = fixedInstant.toEpochMilli()
            ),
            result
        )
    }

    @Test
    fun serializationFailureAfterSnapshotReturnsWriteFailedAndClosesStream() = runBlocking {
        var streamClosed = false
        val stream = object : ByteArrayOutputStream() {
            override fun close() {
                streamClosed = true
                super.close()
            }
        }
        val exporter = SafBackupExporter(
            exportBackupUseCase = ExportBackupUseCase(
                backupRepository = object : BackupRepository {
                    override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope =
                        sampleEnvelope
                },
                backupSerializer = object : BackupSerializer {
                    override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
                        throw IOException("serialization error")
                    }
                }
            ),
            safBackupFileGateway = SafBackupFileGateway(openOutputStream = { stream })
        )

        val result = exporter.exportToUri(testUri, fixedInstant)

        assertEquals(BackupExportResult.Failure(BackupExportError.WriteFailed), result)
        assertTrue(streamClosed)
    }
}
