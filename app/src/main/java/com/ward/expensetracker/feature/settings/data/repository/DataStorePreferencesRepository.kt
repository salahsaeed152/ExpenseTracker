package com.ward.expensetracker.feature.settings.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.settings.data.locale.AppLanguageController
import com.ward.expensetracker.feature.settings.domain.model.AppPreferences
import com.ward.expensetracker.feature.settings.domain.model.AppThemeMode
import com.ward.expensetracker.feature.settings.domain.repository.PreferencesRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

@Singleton
class DataStorePreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val appLanguageController: AppLanguageController
) : PreferencesRepository {

    @Volatile
    private var cachedPreferences: AppPreferences? = null

    override val lastKnownPreferences: AppPreferences?
        get() = cachedPreferences?.copy(language = appLanguageController.getActiveLanguage())

    override val preferences: Flow<AppPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            AppPreferences(
                language = appLanguageController.getActiveLanguage(),
                themeMode = AppThemeMode.fromStorageValue(prefs[Keys.THEME_MODE]),
                defaultCurrency = prefs[Keys.DEFAULT_CURRENCY]
                    ?.let { code -> Currency.entries.firstOrNull { it.code == code } }
                    ?: Currency.EGP
            ).also { resolved ->
                cachedPreferences = resolved
            }
        }

    override suspend fun updateThemeMode(mode: AppThemeMode) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.storageValue
        }
    }

    override suspend fun updateDefaultCurrency(currency: Currency) {
        dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_CURRENCY] = currency.code
        }
    }

    internal object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_CURRENCY = stringPreferencesKey("default_currency")
    }
}
