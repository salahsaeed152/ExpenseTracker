package com.ward.expensetracker.feature.backup.data.saf

import android.content.Context
import android.net.Uri
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportError
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/**
 * Opens a user-selected Storage Access Framework document for read-only backup import.
 *
 * Safety guarantees:
 * - Exclusively owns opening and closing the [InputStream].
 * - Never deletes or modifies the selected URI.
 * - Never creates plaintext temporary files in app cache or storage.
 * - Enforces [maxFileSizeBytes] while reading bytes (never relying solely on SAF metadata).
 * - Never logs backup contents, IDs, notes, or raw exception messages.
 * - Rethrows [CancellationException] and ensures close failures never mask a primary failure.
 */
@Singleton
class SafBackupInputGateway internal constructor(
    private val openInputStream: (Uri) -> InputStream?,
    private val maxFileSizeBytes: Long = BackupFormatConstants.MAX_BACKUP_FILE_SIZE_BYTES
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        openInputStream = { uri -> context.contentResolver.openInputStream(uri) },
        maxFileSizeBytes = BackupFormatConstants.MAX_BACKUP_FILE_SIZE_BYTES
    )

    suspend fun read(
        uri: Uri,
        readBlock: suspend (InputStream) -> BackupImportResult
    ): BackupImportResult {
        val rawStream = try {
            openInputStream(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return BackupImportResult.Failure(BackupImportError.StreamUnavailable)
        } ?: return BackupImportResult.Failure(BackupImportError.StreamUnavailable)

        val limitedStream = SizeLimitingInputStream(rawStream, maxFileSizeBytes)
        var result: BackupImportResult? = null
        var failed = false
        try {
            val blockResult = readBlock(limitedStream)
            result = if (limitedStream.limitExceeded) {
                failed = true
                BackupImportResult.Failure(BackupImportError.FileTooLarge)
            } else {
                blockResult
            }
            if (result is BackupImportResult.Failure) {
                failed = true
            }
        } catch (e: CancellationException) {
            failed = true
            throw e
        } catch (_: BackupFileSizeExceededException) {
            failed = true
            result = BackupImportResult.Failure(BackupImportError.FileTooLarge)
        } catch (_: IOException) {
            failed = true
            result = if (limitedStream.limitExceeded) {
                BackupImportResult.Failure(BackupImportError.FileTooLarge)
            } else {
                BackupImportResult.Failure(BackupImportError.ReadFailed)
            }
        } catch (_: Exception) {
            failed = true
            result = if (limitedStream.limitExceeded) {
                BackupImportResult.Failure(BackupImportError.FileTooLarge)
            } else {
                BackupImportResult.Failure(BackupImportError.Unexpected)
            }
        } finally {
            try {
                rawStream.close()
            } catch (e: CancellationException) {
                if (!failed) {
                    throw e
                }
            } catch (_: IOException) {
                if (!failed) {
                    failed = true
                    result = BackupImportResult.Failure(BackupImportError.ReadFailed)
                }
            } catch (_: Exception) {
                if (!failed) {
                    failed = true
                    result = BackupImportResult.Failure(BackupImportError.Unexpected)
                }
            }
        }

        return result
    }
}

internal class BackupFileSizeExceededException : IOException("Backup file exceeds maximum size")

private class SizeLimitingInputStream(
    private val delegate: InputStream,
    private val maxBytes: Long
) : InputStream() {
    private var bytesRead: Long = 0L
    var limitExceeded: Boolean = false
        private set

    override fun read(): Int {
        if (bytesRead >= maxBytes) {
            val probe = delegate.read()
            if (probe != -1) {
                limitExceeded = true
                throw BackupFileSizeExceededException()
            }
            return -1
        }
        val value = delegate.read()
        if (value != -1) {
            bytesRead++
        }
        return value
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val remaining = maxBytes - bytesRead
        val allowed = if (remaining <= 0L) 1 else minOf(length.toLong(), remaining + 1L).toInt()
        val count = delegate.read(buffer, offset, allowed)
        if (count > 0) {
            bytesRead += count.toLong()
            if (bytesRead > maxBytes) {
                limitExceeded = true
                throw BackupFileSizeExceededException()
            }
        }
        return count
    }

    override fun close() {
        delegate.close()
    }
}
