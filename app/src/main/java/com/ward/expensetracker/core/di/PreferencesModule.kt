package com.ward.expensetracker.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.ward.expensetracker.feature.settings.data.locale.AndroidAppLocaleGateway
import com.ward.expensetracker.feature.settings.data.locale.AppLocaleGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private const val APP_PREFERENCES_NAME = "app_preferences"

private val Context.appPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = APP_PREFERENCES_NAME
)

@Module
@InstallIn(SingletonComponent::class)
object PreferencesModule {
    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> = context.appPreferencesDataStore

    @Provides
    @Singleton
    fun provideAppLocaleGateway(): AppLocaleGateway = AndroidAppLocaleGateway()
}
