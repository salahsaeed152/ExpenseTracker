package com.ward.expensetracker.feature.backup.data.saf

import android.net.Uri
import com.ward.expensetracker.feature.backup.domain.model.BackupImportError
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupParseException
import com.ward.expensetracker.feature.backup.domain.repository.BackupParser
import com.ward.expensetracker.feature.backup.domain.validation.BackupSnapshotValidator
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Coordinates read-only backup import preparation (open → strict parse → validate → preview) on
 * [Dispatchers.IO]. Performs zero database writes and never deletes or modifies the selected URI.
 */
@Singleton
class SafBackupImporter @Inject constructor(
    private val safBackupInputGateway: SafBackupInputGateway,
    private val backupParser: BackupParser,
    private val backupSnapshotValidator: BackupSnapshotValidator
) {
    suspend fun prepareImport(uri: Uri): BackupImportResult = withContext(Dispatchers.IO) {
        safBackupInputGateway.read(uri) { inputStream ->
            val parsed = try {
                backupParser.parse(inputStream)
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupParseException) {
                return@read BackupImportResult.Failure(e.error)
            } catch (e: BackupFileSizeExceededException) {
                throw e
            } catch (_: IOException) {
                return@read BackupImportResult.Failure(BackupImportError.ReadFailed)
            } catch (_: Exception) {
                return@read BackupImportResult.Failure(BackupImportError.Unexpected)
            }
            backupSnapshotValidator.validate(parsed)
        }
    }
}
