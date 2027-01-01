package com.ward.expensetracker.core.di

import com.ward.expensetracker.core.dataspace.DataSpaceMetaStore
import com.ward.expensetracker.core.dataspace.DataStoreDataSpaceMetaStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataSpaceModule {
    @Binds
    @Singleton
    abstract fun bindDataSpaceMetaStore(
        store: DataStoreDataSpaceMetaStore
    ): DataSpaceMetaStore
}
