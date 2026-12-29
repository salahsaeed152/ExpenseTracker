package com.ward.expensetracker.feature.backup.domain.repository

import com.ward.expensetracker.feature.backup.domain.model.ParsedBackup
import java.io.InputStream

interface BackupParser {
    /**
     * Strictly parses a UTF-8 backup JSON document from [inputStream] without closing the
     * caller-owned stream. Unknown-key presence is recorded rather than immediately rejected so
     * compatibility can be evaluated after the full envelope metadata is read.
     */
    fun parse(inputStream: InputStream): ParsedBackup
}
