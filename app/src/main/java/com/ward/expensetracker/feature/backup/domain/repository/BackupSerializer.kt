package com.ward.expensetracker.feature.backup.domain.repository

import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import java.io.OutputStream

interface BackupSerializer {
    /**
     * Progressively writes [envelope] as UTF-8 JSON to [outputStream] and flushes its writer.
     * Callers retain ownership of closing [outputStream] and handling close failures.
     */
    fun write(envelope: BackupEnvelope, outputStream: OutputStream)
}
