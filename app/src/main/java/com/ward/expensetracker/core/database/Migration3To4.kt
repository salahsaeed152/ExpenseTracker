package com.ward.expensetracker.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection

/** Adds initialization marker storage without altering existing accounts, transactions, or categories. */
object Migration3To4 : Migration(3, 4) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.prepare(
            """
            CREATE TABLE IF NOT EXISTS `initialization_markers` (
                `key` TEXT NOT NULL,
                `completedAtUtc` INTEGER NOT NULL,
                PRIMARY KEY(`key`)
            )
            """.trimIndent()
        ).use { it.step() }
    }
}
