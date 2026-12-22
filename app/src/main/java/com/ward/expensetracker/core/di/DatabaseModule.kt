package com.ward.expensetracker.core.di

import android.content.Context
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.feature.accounts.data.local.AccountDao
import com.ward.expensetracker.feature.accounts.data.local.OpeningBalanceDao
import com.ward.expensetracker.feature.categories.data.local.CategoryDao
import com.ward.expensetracker.feature.transactions.data.local.TransactionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): ExpenseTrackerDatabase = ExpenseTrackerDatabase.create(context)

    @Provides
    fun provideAccountDao(database: ExpenseTrackerDatabase): AccountDao =
        database.accountDao()

    @Provides
    fun provideCategoryDao(database: ExpenseTrackerDatabase): CategoryDao =
        database.categoryDao()

    @Provides
    fun provideTransactionDao(database: ExpenseTrackerDatabase): TransactionDao =
        database.transactionDao()

    @Provides
    fun provideOpeningBalanceDao(database: ExpenseTrackerDatabase): OpeningBalanceDao =
        database.openingBalanceDao()
}
