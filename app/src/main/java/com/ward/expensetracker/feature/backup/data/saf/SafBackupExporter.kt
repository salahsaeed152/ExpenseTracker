package com.ward.expensetracker.feature.backup.data.saf

import android.net.Uri
import com.ward.expensetracker.feature.backup.domain.model.BackupExportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupSnapshotResult
import com.ward.expensetracker.feature.backup.domain.usecase.ExportBackupUseCase
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Coordinates snapshot export directly to a user-selected SAF document on [Dispatchers.IO].
 * Reads the complete snapshot before opening the destination URI so snapshot failures cannot
 * truncate an existing document. Intentionally contains no UI or SAF launcher logic.
 */
@Singleton
class SafBackupExporter @Inject constructor(
    private val exportBackupUseCase: ExportBackupUseCase,
    private val safBackupFileGateway: SafBackupFileGateway
) {
    suspend fun exportToUri(
        uri: Uri,
        createdAtUtc: Instant = Instant.now()
    ): BackupExportResult = withContext(Dispatchers.IO) {
        val envelope = when (val snapshot = exportBackupUseCase.prepareSnapshot(createdAtUtc)) {
            is BackupSnapshotResult.Ready -> snapshot.envelope
            is BackupSnapshotResult.Failure -> return@withContext BackupExportResult.Failure(
                snapshot.error
            )
        }
        safBackupFileGateway.write(uri) { outputStream ->
            exportBackupUseCase.writeSnapshot(envelope, outputStream)
        }
    }
}
