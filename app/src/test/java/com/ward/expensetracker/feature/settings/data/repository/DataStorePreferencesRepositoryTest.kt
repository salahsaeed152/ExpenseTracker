package com.ward.expensetracker.feature.settings.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.settings.data.locale.AppLanguageController
import com.ward.expensetracker.feature.settings.data.locale.AppLocaleGateway
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import com.ward.expensetracker.feature.settings.domain.model.AppThemeMode
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DataStorePreferencesRepositoryTest {

    private lateinit var tempDir: File
    private lateinit var localeGateway: FakeAppLocaleGateway
    private lateinit var languageController: AppLanguageController

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("datastore_prefs_test").toFile()
        localeGateway = FakeAppLocaleGateway(appLocaleTags = "en", deviceLocale = "en-US")
        languageController = AppLanguageController(localeGateway)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun defaultsToSystemThemeWhenNoValueStored() = runTest {
        val (dataStore, job) = createTempDataStore("defaults.preferences_pb")
        try {
            val repository = DataStorePreferencesRepository(dataStore, languageController)

            val prefs = repository.preferences.first()
            assertEquals(AppThemeMode.SYSTEM, prefs.themeMode)
            assertEquals(AppLanguage.ENGLISH, prefs.language)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun persistsLightAndDarkThemeModes() = runTest {
        val (dataStore, job) = createTempDataStore("persist.preferences_pb")
        try {
            val repository = DataStorePreferencesRepository(dataStore, languageController)

            repository.updateThemeMode(AppThemeMode.LIGHT)
            assertEquals(AppThemeMode.LIGHT, repository.preferences.first().themeMode)

            repository.updateThemeMode(AppThemeMode.DARK)
            assertEquals(AppThemeMode.DARK, repository.preferences.first().themeMode)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun observesSequentialThemeModeUpdates() = runTest(StandardTestDispatcher()) {
        val (dataStore, job) = createTempDataStore("observe.preferences_pb")
        try {
            val repository = DataStorePreferencesRepository(dataStore, languageController)
            val collected = mutableListOf<AppThemeMode>()
            val collector = launch {
                repository.preferences.take(3).toList().mapTo(collected) { it.themeMode }
            }

            advanceUntilIdle()
            repository.updateThemeMode(AppThemeMode.LIGHT)
            advanceUntilIdle()
            repository.updateThemeMode(AppThemeMode.DARK)
            advanceUntilIdle()
            collector.join()

            assertEquals(
                listOf(AppThemeMode.SYSTEM, AppThemeMode.LIGHT, AppThemeMode.DARK),
                collected
            )
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun unknownStoredThemeValueFallsBackToSystem() = runTest {
        val (dataStore, job) = createTempDataStore("corrupt.preferences_pb")
        try {
            dataStore.edit { prefs ->
                prefs[DataStorePreferencesRepository.Keys.THEME_MODE] = "LEGACY_SEPIA"
            }

            val repository = DataStorePreferencesRepository(dataStore, languageController)
            assertEquals(AppThemeMode.SYSTEM, repository.preferences.first().themeMode)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun persistsThemeModeAcrossRepositoryAndDataStoreRecreation() = runTest {
        val fileName = "recreate.preferences_pb"
        val (firstStore, firstJob) = createTempDataStore(fileName)
        val firstRepo = DataStorePreferencesRepository(firstStore, languageController)
        firstRepo.updateThemeMode(AppThemeMode.DARK)
        assertEquals(AppThemeMode.DARK, firstRepo.preferences.first().themeMode)
        firstJob.cancelAndJoin()

        localeGateway.appLocaleTags = "ar"
        val (secondStore, secondJob) = createTempDataStore(fileName)
        try {
            val secondRepo = DataStorePreferencesRepository(secondStore, languageController)
            val restored = secondRepo.preferences.first()
            assertEquals(AppThemeMode.DARK, restored.themeMode)
            assertEquals(AppLanguage.ARABIC, restored.language)
        } finally {
            secondJob.cancelAndJoin()
        }
    }

    @Test
    fun ioExceptionFallsBackToEmptyPreferences() = runTest {
        val failingStore = FailingDataStore(IOException("disk read error"))
        val repository = DataStorePreferencesRepository(failingStore, languageController)

        val prefs = repository.preferences.first()
        assertEquals(AppThemeMode.SYSTEM, prefs.themeMode)
        assertEquals(AppLanguage.ENGLISH, prefs.language)
    }

    @Test
    fun cancellationExceptionIsNotSwallowed() = runTest {
        val failingStore = FailingDataStore(CancellationException("cancelled"))
        val repository = DataStorePreferencesRepository(failingStore, languageController)

        try {
            repository.preferences.first()
            fail("Expected CancellationException to be rethrown")
        } catch (expected: CancellationException) {
            assertTrue(expected.message == "cancelled")
        }
    }

    @Test
    fun defaultsToEgpCurrencyWhenNoPreferenceExists() = runTest {
        val (dataStore, job) = createTempDataStore("currency_default.preferences_pb")
        try {
            val repository = DataStorePreferencesRepository(dataStore, languageController)

            assertEquals(Currency.EGP, repository.preferences.first().defaultCurrency)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun updatesDefaultCurrencyToSarAndUsd() = runTest {
        val (dataStore, job) = createTempDataStore("currency_updates.preferences_pb")
        try {
            val repository = DataStorePreferencesRepository(dataStore, languageController)

            repository.updateDefaultCurrency(Currency.SAR)
            assertEquals(Currency.SAR, repository.preferences.first().defaultCurrency)

            repository.updateDefaultCurrency(Currency.USD)
            assertEquals(Currency.USD, repository.preferences.first().defaultCurrency)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun multiplePreferenceUpdatesPreserveUnrelatedSettings() = runTest {
        val (dataStore, job) = createTempDataStore("prefs_isolation.preferences_pb")
        try {
            val repository = DataStorePreferencesRepository(dataStore, languageController)

            repository.updateThemeMode(AppThemeMode.LIGHT)
            repository.updateDefaultCurrency(Currency.USD)
            val afterFirst = repository.preferences.first()
            assertEquals(AppThemeMode.LIGHT, afterFirst.themeMode)
            assertEquals(Currency.USD, afterFirst.defaultCurrency)

            repository.updateThemeMode(AppThemeMode.DARK)
            val afterThemeChange = repository.preferences.first()
            assertEquals(AppThemeMode.DARK, afterThemeChange.themeMode)
            assertEquals(Currency.USD, afterThemeChange.defaultCurrency)

            repository.updateDefaultCurrency(Currency.SAR)
            val afterCurrencyChange = repository.preferences.first()
            assertEquals(AppThemeMode.DARK, afterCurrencyChange.themeMode)
            assertEquals(Currency.SAR, afterCurrencyChange.defaultCurrency)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun invalidStoredCurrencyCodeFallsBackToEgp() = runTest {
        val (dataStore, job) = createTempDataStore("currency_invalid.preferences_pb")
        try {
            dataStore.edit { prefs ->
                prefs[DataStorePreferencesRepository.Keys.DEFAULT_CURRENCY] = "EUR"
            }
            val repository = DataStorePreferencesRepository(dataStore, languageController)
            assertEquals(Currency.EGP, repository.preferences.first().defaultCurrency)

            dataStore.edit { prefs ->
                prefs[DataStorePreferencesRepository.Keys.DEFAULT_CURRENCY] = "egp"
            }
            assertEquals(Currency.EGP, repository.preferences.first().defaultCurrency)

            dataStore.edit { prefs ->
                prefs[DataStorePreferencesRepository.Keys.DEFAULT_CURRENCY] = ""
            }
            assertEquals(Currency.EGP, repository.preferences.first().defaultCurrency)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun persistsDefaultCurrencyAcrossRepositoryAndDataStoreRecreation() = runTest {
        val fileName = "currency_recreate.preferences_pb"
        val (firstStore, firstJob) = createTempDataStore(fileName)
        val firstRepo = DataStorePreferencesRepository(firstStore, languageController)
        firstRepo.updateDefaultCurrency(Currency.USD)
        assertEquals(Currency.USD, firstRepo.preferences.first().defaultCurrency)
        firstJob.cancelAndJoin()

        val (secondStore, secondJob) = createTempDataStore(fileName)
        try {
            val secondRepo = DataStorePreferencesRepository(secondStore, languageController)
            assertEquals(Currency.USD, secondRepo.preferences.first().defaultCurrency)
        } finally {
            secondJob.cancelAndJoin()
        }
    }

    @Test
    fun lastKnownPreferencesIsNullBeforeCollectionAndCachesWithFreshLanguageAfterward() = runTest {
        val (dataStore, job) = createTempDataStore("cached_prefs.preferences_pb")
        try {
            val repository = DataStorePreferencesRepository(dataStore, languageController)
            assertEquals(null, repository.lastKnownPreferences)

            repository.updateThemeMode(AppThemeMode.DARK)
            repository.updateDefaultCurrency(Currency.SAR)
            val observed = repository.preferences.first()
            assertEquals(AppThemeMode.DARK, observed.themeMode)
            assertEquals(Currency.SAR, observed.defaultCurrency)

            localeGateway.appLocaleTags = "ar"
            val cached = repository.lastKnownPreferences
            assertEquals(AppThemeMode.DARK, cached?.themeMode)
            assertEquals(Currency.SAR, cached?.defaultCurrency)
            assertEquals(AppLanguage.ARABIC, cached?.language)
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun createTempDataStore(fileName: String): Pair<DataStore<Preferences>, Job> {
        val job = SupervisorJob()
        val scope = CoroutineScope(Dispatchers.IO + job)
        val store = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempDir, fileName) }
        )
        return store to job
    }

    private class FakeAppLocaleGateway(
        var appLocaleTags: String = "",
        private val deviceLocale: String = "en-US"
    ) : AppLocaleGateway {
        override fun getApplicationLocaleTags(): String = appLocaleTags
        override fun setApplicationLocaleTags(languageTags: String) {
            appLocaleTags = languageTags
        }
        override fun getDeviceLocaleTag(): String = deviceLocale
    }

    private class FailingDataStore(
        private val failure: Throwable
    ) : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw failure }

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences
        ): Preferences = emptyPreferences()
    }
}
