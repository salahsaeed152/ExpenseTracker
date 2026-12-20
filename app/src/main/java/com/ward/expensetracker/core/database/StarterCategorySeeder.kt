package com.ward.expensetracker.core.database

import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import java.time.Clock

data class StarterCategoryDefinition(
    val id: String,
    val name: String,
    val categoryType: String
)

/**
 * Atomically seeds starter categories once per database lifetime.
 *
 * Uses [MARKER_KEY] in `initialization_markers` so user renames, archives, or deletions are never
 * overwritten or recreated. Existing databases that already contain any category row (active or
 * archived) receive only the completion marker.
 *
 * Limitation: An existing pre-v4 database where all categories were hard-deleted prior to upgrade
 * is indistinguishable from a database that never contained categories.
 */
object StarterCategorySeeder {
    const val MARKER_KEY = "starter_categories_v1"
    private const val SAVEPOINT_NAME = "starter_category_seed"

    val STARTER_CATEGORIES: List<StarterCategoryDefinition> = listOf(
        StarterCategoryDefinition("seed-expense-food", "Food & Dining", "EXPENSE"),
        StarterCategoryDefinition("seed-expense-groceries", "Groceries", "EXPENSE"),
        StarterCategoryDefinition("seed-expense-transport", "Transport", "EXPENSE"),
        StarterCategoryDefinition("seed-expense-bills", "Bills & Utilities", "EXPENSE"),
        StarterCategoryDefinition("seed-expense-health", "Health", "EXPENSE"),
        StarterCategoryDefinition("seed-expense-shopping", "Shopping", "EXPENSE"),
        StarterCategoryDefinition("seed-expense-fees", "Fees & Charges", "EXPENSE"),
        StarterCategoryDefinition("seed-expense-other", "Other", "EXPENSE"),
        StarterCategoryDefinition("seed-income-salary", "Salary", "INCOME"),
        StarterCategoryDefinition("seed-income-freelance", "Freelance", "INCOME"),
        StarterCategoryDefinition("seed-income-other", "Other", "INCOME")
    )

    fun seedIfNeeded(
        connection: SQLiteConnection,
        clock: Clock = Clock.systemUTC()
    ) {
        // Fast path: avoid acquiring a write lock on every launch after initialization completes.
        if (hasCompletionMarker(connection)) return

        runAtomically(connection) {
            // Re-check inside the write transaction to guard against concurrent initialization.
            if (hasCompletionMarker(connection)) return@runAtomically

            val nowEpochMillis = clock.millis()
            if (!hasAnyCategoryRow(connection)) {
                insertStarterCategories(connection, nowEpochMillis)
            }
            insertCompletionMarker(connection, nowEpochMillis)
        }
    }

    private fun runAtomically(connection: SQLiteConnection, block: () -> Unit) {
        if (!connection.inTransaction()) {
            connection.execute("BEGIN IMMEDIATE")
            try {
                block()
                connection.execute("COMMIT")
            } catch (failure: Throwable) {
                try {
                    connection.execute("ROLLBACK")
                } catch (rollbackFailure: Throwable) {
                    failure.addSuppressed(rollbackFailure)
                }
                throw failure
            }
        } else {
            connection.execute("SAVEPOINT $SAVEPOINT_NAME")
            try {
                block()
                connection.execute("RELEASE SAVEPOINT $SAVEPOINT_NAME")
            } catch (failure: Throwable) {
                try {
                    connection.execute("ROLLBACK TO SAVEPOINT $SAVEPOINT_NAME")
                } catch (rollbackFailure: Throwable) {
                    failure.addSuppressed(rollbackFailure)
                }
                try {
                    connection.execute("RELEASE SAVEPOINT $SAVEPOINT_NAME")
                } catch (releaseFailure: Throwable) {
                    failure.addSuppressed(releaseFailure)
                }
                throw failure
            }
        }
    }

    private fun hasCompletionMarker(connection: SQLiteConnection): Boolean =
        connection.prepare(
            "SELECT 1 FROM `initialization_markers` WHERE `key` = ? LIMIT 1"
        ).use { statement ->
            statement.bindText(1, MARKER_KEY)
            statement.step()
        }

    private fun hasAnyCategoryRow(connection: SQLiteConnection): Boolean =
        connection.prepare(
            "SELECT 1 FROM `categories` LIMIT 1"
        ).use { statement ->
            statement.step()
        }

    private fun insertStarterCategories(connection: SQLiteConnection, nowEpochMillis: Long) {
        connection.prepare(
            """
            INSERT OR IGNORE INTO `categories` (
                `id`, `name`, `categoryType`, `createdAtUtc`, `updatedAtUtc`, `archivedAtUtc`
            ) VALUES (?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { statement ->
            for (category in STARTER_CATEGORIES) {
                statement.reset()
                statement.clearBindings()
                statement.bindText(1, category.id)
                statement.bindText(2, category.name)
                statement.bindText(3, category.categoryType)
                statement.bindLong(4, nowEpochMillis)
                statement.bindLong(5, nowEpochMillis)
                statement.bindNull(6)
                statement.step()
            }
        }
    }

    private fun insertCompletionMarker(connection: SQLiteConnection, nowEpochMillis: Long) {
        connection.prepare(
            "INSERT INTO `initialization_markers` (`key`, `completedAtUtc`) VALUES (?, ?)"
        ).use { statement ->
            statement.bindText(1, MARKER_KEY)
            statement.bindLong(2, nowEpochMillis)
            statement.step()
        }
    }

    private fun SQLiteConnection.execute(sql: String) {
        prepare(sql).use { it.step() }
    }
}

class StarterCategoryDatabaseCallback(
    private val clock: Clock = Clock.systemUTC()
) : RoomDatabase.Callback() {
    override suspend fun onCreate(connection: SQLiteConnection) {
        StarterCategorySeeder.seedIfNeeded(connection, clock)
    }

    override suspend fun onOpen(connection: SQLiteConnection) {
        StarterCategorySeeder.seedIfNeeded(connection, clock)
    }
}
