package com.ward.expensetracker.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection

/** Adds opening balance storage without altering existing accounts, transactions, categories, or markers. */
object Migration4To5 : Migration(4, 5) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execute(
            """
            CREATE TABLE IF NOT EXISTS `opening_balances` (
                `id` TEXT NOT NULL,
                `accountId` TEXT NOT NULL,
                `amountMinorUnits` INTEGER NOT NULL,
                `amountCurrencyCode` TEXT NOT NULL,
                `effectiveAtUtc` INTEGER NOT NULL,
                `createdAtUtc` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        connection.execute(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_opening_balances_accountId` ON `opening_balances` (`accountId`)"
        )
    }
}

private fun SQLiteConnection.execute(sql: String) {
    prepare(sql).use { it.step() }
}
