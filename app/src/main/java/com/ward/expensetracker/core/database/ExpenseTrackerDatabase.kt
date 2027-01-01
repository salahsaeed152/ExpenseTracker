package com.ward.expensetracker.core.database

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.feature.accounts.data.local.AccountDao
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.accounts.data.local.OpeningBalanceDao
import com.ward.expensetracker.feature.accounts.data.local.OpeningBalanceEntity
import com.ward.expensetracker.feature.categories.data.local.CategoryDao
import com.ward.expensetracker.feature.categories.data.local.CategoryEntity
import com.ward.expensetracker.feature.transactions.data.local.TransactionDao
import com.ward.expensetracker.feature.transactions.data.local.TransactionEntity

@Database(
    entities = [
        AccountEntity::class,
        TransactionEntity::class,
        CategoryEntity::class,
        InitializationMarkerEntity::class,
        OpeningBalanceEntity::class
    ],
    version = 5,
    exportSchema = true
)
abstract class ExpenseTrackerDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun initializationMarkerDao(): InitializationMarkerDao
    abstract fun openingBalanceDao(): OpeningBalanceDao

    companion object {
        const val LEGACY_DATABASE_NAME = "expense_tracker.db"
        private const val DATABASE_NAME = LEGACY_DATABASE_NAME

        fun create(context: Context): ExpenseTrackerDatabase =
            create(context = context, databaseName = DATABASE_NAME)

        fun create(
            context: Context,
            databaseName: String
        ): ExpenseTrackerDatabase {
            require(databaseName.isNotBlank()) { "Database name must not be blank" }
            return Room.databaseBuilder<ExpenseTrackerDatabase>(
                context.applicationContext,
                databaseName
            )
                .setDriver(AndroidSQLiteDriver())
                .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5)
                .addCallback(StarterCategoryDatabaseCallback())
                .build()
        }
    }
}
