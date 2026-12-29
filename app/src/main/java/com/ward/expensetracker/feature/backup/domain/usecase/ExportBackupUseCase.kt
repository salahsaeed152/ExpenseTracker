package com.ward.expensetracker.feature.backup.domain.usecase

import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupExportError
import com.ward.expensetracker.feature.backup.domain.model.BackupExportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupSnapshotResult
import com.ward.expensetracker.feature.backup.domain.repository.BackupRepository
import com.ward.expensetracker.feature.backup.domain.repository.BackupSerializer
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

class ExportBackupUseCase @Inject constructor(
    private val backupRepository: BackupRepository,
    private val backupSerializer: BackupSerializer
) {
    /**
     * Reads a consistent snapshot before any destination stream is opened so snapshot failures
     * cannot open or truncate a user document.
     */
    suspend fun prepareSnapshot(
        createdAtUtc: Instant = Instant.now()
    ): BackupSnapshotResult {
        val timestampMillis = createdAtUtc.toEpochMilli()
        return try {
            BackupSnapshotResult.Ready(backupRepository.readSnapshot(timestampMillis))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            BackupSnapshotResult.Failure(BackupExportError.SnapshotReadFailed)
        }
    }

    /** Serializes a previously prepared [envelope] into the caller-owned [outputStream]. */
    fun writeSnapshot(
        envelope: BackupEnvelope,
        outputStream: OutputStream
    ): BackupExportResult = try {
        backupSerializer.write(envelope, outputStream)
        BackupExportResult.Success(
            recordCounts = envelope.data.recordCounts(),
            createdAtUtc = envelope.createdAtUtc
        )
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        BackupExportResult.Failure(BackupExportError.WriteFailed)
    } catch (_: Exception) {
        BackupExportResult.Failure(BackupExportError.Unexpected)
    }

    suspend operator fun invoke(
        outputStream: OutputStream,
        createdAtUtc: Instant = Instant.now()
    ): BackupExportResult {
        val envelope = when (val snapshot = prepareSnapshot(createdAtUtc)) {
            is BackupSnapshotResult.Ready -> snapshot.envelope
            is BackupSnapshotResult.Failure -> return BackupExportResult.Failure(snapshot.error)
        }
        return writeSnapshot(envelope, outputStream)
    }
}
