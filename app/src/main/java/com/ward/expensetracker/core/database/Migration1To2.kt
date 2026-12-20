package com.ward.expensetracker.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection

/** Adds transaction storage without recreating or altering the existing accounts table. */
object Migration1To2 : Migration(1, 2) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execute(
            """
            CREATE TABLE IF NOT EXISTS `transactions` (
                `id` TEXT NOT NULL,
                `transactionType` TEXT NOT NULL,
                `occurredAtUtc` INTEGER NOT NULL,
                `createdAtUtc` INTEGER NOT NULL,
                `note` TEXT,
                `voidedAtUtc` INTEGER,
                `sourceAccountId` TEXT,
                `destinationAccountId` TEXT,
                `amountMinorUnits` INTEGER,
                `amountCurrencyCode` TEXT,
                `categoryId` TEXT,
                `reportingCurrencyCode` TEXT,
                `reportingEgpPerUnit` TEXT,
                `reportingRecordedAtUtc` INTEGER,
                `sentAmountMinorUnits` INTEGER,
                `sentCurrencyCode` TEXT,
                `receivedAmountMinorUnits` INTEGER,
                `receivedCurrencyCode` TEXT,
                `transferRateFromCurrencyCode` TEXT,
                `transferRateToCurrencyCode` TEXT,
                `transferRateToPerFrom` TEXT,
                `transferRateAppliedAtUtc` INTEGER,
                `transferFeeForId` TEXT,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`sourceAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`destinationAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`transferFeeForId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        connection.execute(
            "CREATE INDEX IF NOT EXISTS `index_transactions_occurredAtUtc` ON `transactions` (`occurredAtUtc`)"
        )
        connection.execute(
            "CREATE INDEX IF NOT EXISTS `index_transactions_sourceAccountId_occurredAtUtc` ON `transactions` (`sourceAccountId`, `occurredAtUtc`)"
        )
        connection.execute(
            "CREATE INDEX IF NOT EXISTS `index_transactions_destinationAccountId_occurredAtUtc` ON `transactions` (`destinationAccountId`, `occurredAtUtc`)"
        )
        connection.execute(
            "CREATE INDEX IF NOT EXISTS `index_transactions_categoryId_occurredAtUtc` ON `transactions` (`categoryId`, `occurredAtUtc`)"
        )
        connection.execute(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_transferFeeForId` ON `transactions` (`transferFeeForId`)"
        )
    }
}

private fun SQLiteConnection.execute(sql: String) {
    prepare(sql).use { it.step() }
}
