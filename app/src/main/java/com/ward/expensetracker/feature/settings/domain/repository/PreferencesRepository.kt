package com.ward.expensetracker.feature.settings.domain.repository

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.settings.domain.model.AppPreferences
import com.ward.expensetracker.feature.settings.domain.model.AppThemeMode
import kotlinx.coroutines.flow.Flow

interface PreferencesRepository {
    val lastKnownPreferences: AppPreferences?
        get() = null
    val preferences: Flow<AppPreferences>
    suspend fun updateThemeMode(mode: AppThemeMode)
    suspend fun updateDefaultCurrency(currency: Currency)
}
