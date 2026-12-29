package com.ward.expensetracker.feature.backup.domain.usecase

import com.ward.expensetracker.feature.backup.domain.model.AccountBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupExportError
import com.ward.expensetracker.feature.backup.domain.model.BackupExportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupFileNameGenerator
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupRecordCounts
import com.ward.expensetracker.feature.backup.domain.model.InitializationMarkerBackupRecord
import com.ward.expensetracker.feature.backup.domain.repository.BackupRepository
import com.ward.expensetracker.feature.backup.domain.repository.BackupSerializer
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportBackupUseCaseTest {

    private val fixedInstant = Instant.parse("2026-12-29T15:04:59Z")
    private val sampleEnvelope = BackupEnvelope(
        applicationId = BackupFormatConstants.APPLICATION_ID,
        backupFormatVersion = BackupFormatConstants.FORMAT_VERSION,
        minCompatibleBackupVersion = BackupFormatConstants.MIN_COMPATIBLE_VERSION,
        databaseSchemaVersion = 5,
        createdAtUtc = fixedInstant.toEpochMilli(),
        data = BackupDataSnapshot(
            accounts = listOf(
                AccountBackupRecord(
                    id = "acc-1",
                    name = "Cash",
                    accountType = "CASH",
                    currencyCode = "EGP",
                    createdAtUtc = 100L,
                    updatedAtUtc = 100L,
                    archivedAtUtc = null
                )
            ),
            categories = emptyList(),
            openingBalances = emptyList(),
            transactions = emptyList(),
            initializationMarkers = listOf(
                InitializationMarkerBackupRecord("starter_categories_seeded", 50L)
            )
        )
    )

    @Test
    fun returnsSuccessWithRecordCountsAndTimestamp() = runBlocking {
        var capturedTimestamp: Long? = null
        var capturedEnvelope: BackupEnvelope? = null
        val useCase = ExportBackupUseCase(
            backupRepository = object : BackupRepository {
                override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope {
                    capturedTimestamp = createdAtUtc
                    return sampleEnvelope
                }
            },
            backupSerializer = object : BackupSerializer {
                override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
                    capturedEnvelope = envelope
                    outputStream.write(byteArrayOf(1, 2, 3))
                }
            }
        )

        val result = useCase(ByteArrayOutputStream(), fixedInstant)

        assertEquals(fixedInstant.toEpochMilli(), capturedTimestamp)
        assertSame(sampleEnvelope, capturedEnvelope)
        assertEquals(
            BackupExportResult.Success(
                recordCounts = BackupRecordCounts(
                    accounts = 1,
                    categories = 0,
                    openingBalances = 0,
                    transactions = 0,
                    initializationMarkers = 1
                ),
                createdAtUtc = fixedInstant.toEpochMilli()
            ),
            result
        )
        assertEquals(2, (result as BackupExportResult.Success).recordCounts.total)
    }

    @Test
    fun returnsSnapshotReadFailedWhenRepositoryThrows() = runBlocking {
        var serializerCalled = false
        val useCase = ExportBackupUseCase(
            backupRepository = object : BackupRepository {
                override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope {
                    throw IllegalStateException("db failure")
                }
            },
            backupSerializer = object : BackupSerializer {
                override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
                    serializerCalled = true
                }
            }
        )

        val result = useCase(ByteArrayOutputStream(), fixedInstant)

        assertEquals(BackupExportResult.Failure(BackupExportError.SnapshotReadFailed), result)
        assertTrue(!serializerCalled)
    }

    @Test
    fun returnsWriteFailedWhenSerializerThrowsIoException() = runBlocking {
        val useCase = ExportBackupUseCase(
            backupRepository = object : BackupRepository {
                override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope = sampleEnvelope
            },
            backupSerializer = object : BackupSerializer {
                override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
                    throw IOException("write error")
                }
            }
        )

        val result = useCase(ByteArrayOutputStream(), fixedInstant)

        assertEquals(BackupExportResult.Failure(BackupExportError.WriteFailed), result)
    }

    @Test
    fun returnsUnexpectedWhenSerializerThrowsNonIoException() = runBlocking {
        val useCase = ExportBackupUseCase(
            backupRepository = object : BackupRepository {
                override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope = sampleEnvelope
            },
            backupSerializer = object : BackupSerializer {
                override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
                    throw IllegalArgumentException("bad state")
                }
            }
        )

        val result = useCase(ByteArrayOutputStream(), fixedInstant)

        assertEquals(BackupExportResult.Failure(BackupExportError.Unexpected), result)
    }

    @Test
    fun rethrowsCancellationFromRepositoryAndSerializer() = runBlocking {
        val repoCancelledUseCase = ExportBackupUseCase(
            backupRepository = object : BackupRepository {
                override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope {
                    throw CancellationException("repo cancelled")
                }
            },
            backupSerializer = object : BackupSerializer {
                override fun write(envelope: BackupEnvelope, outputStream: OutputStream) = Unit
            }
        )

        var repoCaught = false
        try {
            repoCancelledUseCase(ByteArrayOutputStream(), fixedInstant)
        } catch (_: CancellationException) {
            repoCaught = true
        }
        assertTrue(repoCaught)

        val serializerCancelledUseCase = ExportBackupUseCase(
            backupRepository = object : BackupRepository {
                override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope = sampleEnvelope
            },
            backupSerializer = object : BackupSerializer {
                override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
                    throw CancellationException("write cancelled")
                }
            }
        )

        var serializerCaught = false
        try {
            serializerCancelledUseCase(ByteArrayOutputStream(), fixedInstant)
        } catch (_: CancellationException) {
            serializerCaught = true
        }
        assertTrue(serializerCaught)
    }

    @Test
    fun fileNameGeneratorIsDeterministicAndLocaleIndependent() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals(
                "expensetracker-backup-2026-12-29-1504.json",
                BackupFileNameGenerator.createFileName(fixedInstant)
            )

            Locale.setDefault(Locale.US)
            assertEquals(
                "expensetracker-backup-2026-12-29-1504.json",
                BackupFileNameGenerator.createFileName(fixedInstant)
            )
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun formatConstantsPreserveV1CompatibilityBaseline() {
        assertEquals(1, BackupFormatConstants.FORMAT_VERSION)
        assertEquals(1, BackupFormatConstants.MIN_COMPATIBLE_VERSION)
    }

    @Test
    fun prepareAndWriteSnapshotCanBeExecutedSeparatelyWithoutDuplicateReads() = runBlocking {
        var readCount = 0
        val useCase = ExportBackupUseCase(
            backupRepository = object : BackupRepository {
                override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope {
                    readCount++
                    return sampleEnvelope
                }
            },
            backupSerializer = object : BackupSerializer {
                override fun write(envelope: BackupEnvelope, outputStream: OutputStream) {
                    outputStream.write("{\"ok\":true}".toByteArray(Charsets.UTF_8))
                }
            }
        )

        val prepared = useCase.prepareSnapshot(fixedInstant)
        assertTrue(prepared is com.ward.expensetracker.feature.backup.domain.model.BackupSnapshotResult.Ready)
        val ready = prepared as com.ward.expensetracker.feature.backup.domain.model.BackupSnapshotResult.Ready
        val output = ByteArrayOutputStream()
        val result = useCase.writeSnapshot(ready.envelope, output)

        assertEquals(1, readCount)
        assertEquals("{\"ok\":true}", output.toString(Charsets.UTF_8.name()))
        assertTrue(result is BackupExportResult.Success)
    }
}
