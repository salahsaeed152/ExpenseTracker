package com.ward.expensetracker.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection

/** Adds Category storage without rebuilding or changing existing account or transaction rows. */
object Migration2To3 : Migration(2, 3) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execute(
            """
            CREATE TABLE IF NOT EXISTS `categories` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `categoryType` TEXT NOT NULL,
                `createdAtUtc` INTEGER NOT NULL,
                `updatedAtUtc` INTEGER NOT NULL,
                `archivedAtUtc` INTEGER,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        connection.execute(
            "CREATE INDEX IF NOT EXISTS `index_categories_archivedAtUtc` ON `categories` (`archivedAtUtc`)"
        )
    }
}

private fun SQLiteConnection.execute(sql: String) {
    prepare(sql).use { it.step() }
}
