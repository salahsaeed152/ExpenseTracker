package com.ward.expensetracker.core.di

import com.ward.expensetracker.feature.accounts.data.repository.RoomAccountRepository
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.categories.data.repository.RoomCategoryRepository
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import com.ward.expensetracker.feature.transactions.data.repository.RoomTransactionRepository
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun bindAccountRepository(
        repository: RoomAccountRepository
    ): AccountRepository

    @Binds
    @Singleton
    abstract fun bindCategoryRepository(
        repository: RoomCategoryRepository
    ): CategoryRepository

    @Binds
    @Singleton
    abstract fun bindTransactionRepository(
        repository: RoomTransactionRepository
    ): TransactionRepository
}
