package com.ward.expensetracker.feature.backup.data.saf

import android.content.Context
import android.net.Uri
import com.ward.expensetracker.feature.backup.domain.model.BackupExportError
import com.ward.expensetracker.feature.backup.domain.model.BackupExportResult
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/**
 * Streams backup output directly to a user-selected Storage Access Framework document URI.
 *
 * Safety guarantees:
 * - Never automatically deletes destination URIs on export failure or cancellation. Because this
 *   phase has no verified exclusive document-creation flow, arbitrary URIs must always be
 *   preserved, and no caller-controlled delete/ownership flag is exposed.
 * - Never creates plaintext temporary files in app cache or storage.
 * - Never logs backup contents or exception details containing financial data.
 * - Exclusively owns opening, flushing, and closing the output stream.
 * - Flush and close errors are surfaced as [BackupExportError.WriteFailed] without masking a
 *   primary failure or cancellation.
 *
 * Known limitation:
 * - If serialization, flush, or close fails after the destination stream is opened, the
 *   destination document may contain incomplete JSON. This gateway intentionally does not delete
 *   the destination to recover; a future phase may adopt a separately created temporary/new
 *   document and safe replacement workflow.
 */
@Singleton
class SafBackupFileGateway internal constructor(
    private val openOutputStream: (Uri) -> OutputStream?
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        openOutputStream = { uri -> context.contentResolver.openOutputStream(uri, "wt") }
    )

    suspend fun write(
        uri: Uri,
        writeBlock: suspend (OutputStream) -> BackupExportResult
    ): BackupExportResult {
        val outputStream = try {
            openOutputStream(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return BackupExportResult.Failure(BackupExportError.StreamUnavailable)
        } ?: return BackupExportResult.Failure(BackupExportError.StreamUnavailable)

        var result: BackupExportResult? = null
        var failed = false
        try {
            val writeResult = writeBlock(outputStream)
            result = writeResult
            if (writeResult is BackupExportResult.Failure) {
                failed = true
            } else {
                outputStream.flush()
            }
        } catch (e: CancellationException) {
            failed = true
            throw e
        } catch (_: IOException) {
            failed = true
            result = BackupExportResult.Failure(BackupExportError.WriteFailed)
        } catch (_: Exception) {
            failed = true
            result = BackupExportResult.Failure(BackupExportError.Unexpected)
        } finally {
            try {
                outputStream.close()
            } catch (e: CancellationException) {
                if (!failed) {
                    throw e
                }
            } catch (_: IOException) {
                if (!failed) {
                    failed = true
                    result = BackupExportResult.Failure(BackupExportError.WriteFailed)
                }
            } catch (_: Exception) {
                if (!failed) {
                    failed = true
                    result = BackupExportResult.Failure(BackupExportError.Unexpected)
                }
            }
        }

        return result
    }
}
