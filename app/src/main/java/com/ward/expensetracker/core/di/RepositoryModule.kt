package com.ward.expensetracker.core.di

import com.ward.expensetracker.feature.accounts.data.repository.RoomAccountRepository
import com.ward.expensetracker.feature.accounts.data.repository.RoomOpeningBalanceRepository
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceRepository
import com.ward.expensetracker.feature.backup.data.local.RoomBackupRepository
import com.ward.expensetracker.feature.backup.data.local.RoomBackupRestoreRepository
import com.ward.expensetracker.feature.backup.data.serialization.BackupJsonCodec
import com.ward.expensetracker.feature.backup.data.serialization.BackupJsonParser
import com.ward.expensetracker.feature.backup.domain.repository.BackupParser
import com.ward.expensetracker.feature.backup.domain.repository.BackupRepository
import com.ward.expensetracker.feature.backup.domain.repository.BackupRestoreRepository
import com.ward.expensetracker.feature.backup.domain.repository.BackupSerializer
import com.ward.expensetracker.feature.categories.data.repository.RoomCategoryRepository
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import com.ward.expensetracker.feature.reports.data.repository.RoomReportSnapshotRepository
import com.ward.expensetracker.feature.reports.domain.repository.ReportSnapshotRepository
import com.ward.expensetracker.feature.settings.data.repository.DataStorePreferencesRepository
import com.ward.expensetracker.feature.settings.domain.repository.PreferencesRepository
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

    @Binds
    @Singleton
    abstract fun bindOpeningBalanceRepository(
        repository: RoomOpeningBalanceRepository
    ): OpeningBalanceRepository

    @Binds
    @Singleton
    abstract fun bindPreferencesRepository(
        repository: DataStorePreferencesRepository
    ): PreferencesRepository

    @Binds
    @Singleton
    abstract fun bindBackupRepository(
        repository: RoomBackupRepository
    ): BackupRepository

    @Binds
    @Singleton
    abstract fun bindBackupSerializer(
        serializer: BackupJsonCodec
    ): BackupSerializer

    @Binds
    @Singleton
    abstract fun bindBackupParser(
        parser: BackupJsonParser
    ): BackupParser

    @Binds
    @Singleton
    abstract fun bindBackupRestoreRepository(
        repository: RoomBackupRestoreRepository
    ): BackupRestoreRepository

    @Binds
    @Singleton
    abstract fun bindReportSnapshotRepository(
        repository: RoomReportSnapshotRepository
    ): ReportSnapshotRepository
}
