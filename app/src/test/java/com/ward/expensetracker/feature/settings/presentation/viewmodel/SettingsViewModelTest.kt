package com.ward.expensetracker.feature.settings.presentation.viewmodel

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.settings.data.locale.AppLanguageController
import com.ward.expensetracker.feature.settings.data.locale.AppLocaleGateway
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import com.ward.expensetracker.feature.settings.domain.model.AppPreferences
import com.ward.expensetracker.feature.settings.domain.model.AppThemeMode
import com.ward.expensetracker.feature.settings.domain.repository.PreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private lateinit var dispatcher: TestDispatcher
    private lateinit var preferencesRepository: FakePreferencesRepository
    private lateinit var localeGateway: FakeAppLocaleGateway
    private lateinit var languageController: AppLanguageController

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        localeGateway = FakeAppLocaleGateway(appLocaleTags = "en", deviceLocale = "en-US")
        languageController = AppLanguageController(localeGateway)
        preferencesRepository = FakePreferencesRepository(languageController)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun startsLoadingWithActiveLanguageBeforeFirstEmission() = runTest(dispatcher) {
        localeGateway.appLocaleTags = "ar"
        val viewModel = viewModel()

        val initial = viewModel.uiState.value
        assertTrue(initial.isLoading)
        assertFalse(initial.hasObservedPreferences)
        assertEquals(AppLanguage.ARABIC, initial.language)
        assertEquals(AppThemeMode.SYSTEM, initial.themeMode)
        assertEquals(Currency.EGP, initial.defaultCurrency)
        assertNull(initial.observationError)
        assertNull(initial.saveError)
        assertNull(initial.activeOperation)
    }

    @Test
    fun observesPreferencesAndUpdatesStateOnNewEmissions() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()

        preferencesRepository.emit(
            AppPreferences(
                language = AppLanguage.ENGLISH,
                themeMode = AppThemeMode.DARK,
                defaultCurrency = Currency.SAR
            )
        )
        runCurrent()

        val first = viewModel.uiState.value
        assertFalse(first.isLoading)
        assertTrue(first.hasObservedPreferences)
        assertEquals(AppLanguage.ENGLISH, first.language)
        assertEquals(AppThemeMode.DARK, first.themeMode)
        assertEquals(Currency.SAR, first.defaultCurrency)
        assertNull(first.observationError)

        preferencesRepository.emit(
            AppPreferences(
                language = AppLanguage.ARABIC,
                themeMode = AppThemeMode.LIGHT,
                defaultCurrency = Currency.USD
            )
        )
        runCurrent()

        val second = viewModel.uiState.value
        assertEquals(AppLanguage.ARABIC, second.language)
        assertEquals(AppThemeMode.LIGHT, second.themeMode)
        assertEquals(Currency.USD, second.defaultCurrency)
    }

    @Test
    fun handlesObservationFailureWithoutCrashingAndAllowsRetry() = runTest(dispatcher) {
        preferencesRepository.preferencesFlowOverride = flow {
            throw IllegalStateException("DataStore read failed")
        }
        val viewModel = viewModel()
        runCurrent()

        val failedState = viewModel.uiState.value
        assertFalse(failedState.isLoading)
        assertFalse(failedState.hasObservedPreferences)
        assertEquals(SettingsObservationError.Unexpected, failedState.observationError)

        preferencesRepository.preferencesFlowOverride = null
        viewModel.retryObservation()
        runCurrent()
        preferencesRepository.emit(
            AppPreferences(
                language = AppLanguage.ENGLISH,
                themeMode = AppThemeMode.DARK,
                defaultCurrency = Currency.USD
            )
        )
        runCurrent()

        val recovered = viewModel.uiState.value
        assertFalse(recovered.isLoading)
        assertTrue(recovered.hasObservedPreferences)
        assertNull(recovered.observationError)
        assertEquals(AppThemeMode.DARK, recovered.themeMode)
        assertEquals(Currency.USD, recovered.defaultCurrency)
    }

    @Test
    fun rethrowsCancellationExceptionDuringObservation() = runTest(dispatcher) {
        var completionCause: Throwable? = null
        preferencesRepository.preferencesFlowOverride = flow<AppPreferences> {
            throw CancellationException("stream cancelled")
        }.onCompletion { cause ->
            completionCause = cause
        }

        val viewModel = viewModel()
        runCurrent()

        assertTrue(completionCause is CancellationException)
        assertNull(viewModel.uiState.value.observationError)
    }

    @Test
    fun selectLanguageSwitchesBetweenArabicAndEnglishWithoutTouchingRepository() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            runCurrent()
            preferencesRepository.emit(AppPreferences(language = AppLanguage.ENGLISH))
            runCurrent()

            viewModel.selectLanguage(AppLanguage.ARABIC)
            advanceUntilIdle()
            assertEquals(listOf("ar"), localeGateway.setCalls)
            assertEquals(AppLanguage.ARABIC, viewModel.uiState.value.language)
            assertNull(viewModel.uiState.value.saveError)
            assertNull(viewModel.uiState.value.activeOperation)

            viewModel.selectLanguage(AppLanguage.ENGLISH)
            advanceUntilIdle()
            assertEquals(listOf("ar", "en"), localeGateway.setCalls)
            assertEquals(AppLanguage.ENGLISH, viewModel.uiState.value.language)
            assertTrue(preferencesRepository.themeUpdates.isEmpty())
            assertTrue(preferencesRepository.currencyUpdates.isEmpty())
        }

    @Test
    fun selectLanguageShowsLoadingStateBeforeApplyingLocaleAndClearsAfterSettle() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            runCurrent()
            preferencesRepository.emit(AppPreferences(language = AppLanguage.ENGLISH))
            runCurrent()

            viewModel.selectLanguage(AppLanguage.ARABIC)
            runCurrent()

            assertEquals(SettingsOperation.UPDATE_LANGUAGE, viewModel.uiState.value.activeOperation)
            assertTrue(viewModel.uiState.value.isLanguageSwitching)
            assertTrue(localeGateway.setCalls.isEmpty())

            // Duplicate taps while switching are ignored.
            viewModel.selectLanguage(AppLanguage.ENGLISH)
            viewModel.selectLanguage(AppLanguage.ARABIC)

            advanceTimeBy(viewModel.preLanguageApplyDelayMs)
            runCurrent()

            assertEquals(listOf("ar"), localeGateway.setCalls)
            assertEquals(AppLanguage.ARABIC, viewModel.uiState.value.language)
            assertEquals(SettingsOperation.UPDATE_LANGUAGE, viewModel.uiState.value.activeOperation)

            advanceUntilIdle()

            assertNull(viewModel.uiState.value.activeOperation)
            assertFalse(viewModel.uiState.value.isLanguageSwitching)
            assertEquals(listOf("ar"), localeGateway.setCalls)
        }

    @Test
    fun onScreenResumedSyncsLanguageFromSystemLocaleChanges() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        preferencesRepository.emit(AppPreferences(language = AppLanguage.ENGLISH))
        runCurrent()
        assertEquals(AppLanguage.ENGLISH, viewModel.uiState.value.language)

        localeGateway.appLocaleTags = "ar"
        viewModel.onScreenResumed()

        assertEquals(AppLanguage.ARABIC, viewModel.uiState.value.language)
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun selectLanguageIsNoOpWhenAlreadyActive() = runTest(dispatcher) {
        localeGateway.appLocaleTags = "ar"
        val viewModel = viewModel()
        runCurrent()

        viewModel.selectLanguage(AppLanguage.ARABIC)
        advanceUntilIdle()

        assertTrue(localeGateway.setCalls.isEmpty())
        assertEquals(AppLanguage.ARABIC, viewModel.uiState.value.language)
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun selectLanguageFailureSetsErrorAndSubsequentSuccessClearsIt() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        preferencesRepository.emit(AppPreferences(language = AppLanguage.ENGLISH))
        runCurrent()

        localeGateway.setError = IllegalStateException("locale failure")
        viewModel.selectLanguage(AppLanguage.ARABIC)
        advanceUntilIdle()

        assertEquals(SettingsSaveError.LanguageUpdateFailed, viewModel.uiState.value.saveError)
        assertEquals(AppLanguage.ENGLISH, viewModel.uiState.value.language)
        assertNull(viewModel.uiState.value.activeOperation)

        localeGateway.setError = null
        viewModel.selectLanguage(AppLanguage.ARABIC)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.saveError)
        assertEquals(AppLanguage.ARABIC, viewModel.uiState.value.language)
        assertEquals(listOf("ar"), localeGateway.setCalls)
    }

    @Test
    fun selectThemeModeUpdatesSystemLightAndDarkThroughRepository() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        preferencesRepository.emit(AppPreferences(themeMode = AppThemeMode.SYSTEM))
        runCurrent()

        viewModel.selectThemeMode(AppThemeMode.LIGHT)
        advanceUntilIdle()
        assertEquals(AppThemeMode.LIGHT, viewModel.uiState.value.themeMode)

        viewModel.selectThemeMode(AppThemeMode.DARK)
        advanceUntilIdle()
        assertEquals(AppThemeMode.DARK, viewModel.uiState.value.themeMode)

        viewModel.selectThemeMode(AppThemeMode.SYSTEM)
        advanceUntilIdle()
        assertEquals(AppThemeMode.SYSTEM, viewModel.uiState.value.themeMode)

        assertEquals(
            listOf(AppThemeMode.LIGHT, AppThemeMode.DARK, AppThemeMode.SYSTEM),
            preferencesRepository.themeUpdates
        )
        assertNull(viewModel.uiState.value.saveError)
    }

    @Test
    fun selectThemeModeIsNoOpWhenSameModeAlreadyObserved() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        preferencesRepository.emit(AppPreferences(themeMode = AppThemeMode.DARK))
        runCurrent()

        viewModel.selectThemeMode(AppThemeMode.DARK)
        advanceUntilIdle()

        assertTrue(preferencesRepository.themeUpdates.isEmpty())
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun selectThemeModeFailureSetsErrorKeepsObservationActiveAndClearsOnSuccess() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            runCurrent()
            preferencesRepository.emit(AppPreferences(themeMode = AppThemeMode.SYSTEM))
            runCurrent()

            preferencesRepository.themeUpdateError = IllegalStateException("disk full")
            viewModel.selectThemeMode(AppThemeMode.DARK)
            advanceUntilIdle()

            assertEquals(SettingsSaveError.ThemeModeUpdateFailed, viewModel.uiState.value.saveError)
            assertEquals(AppThemeMode.SYSTEM, viewModel.uiState.value.themeMode)
            assertNull(viewModel.uiState.value.activeOperation)

            // Observation remains active after a failed write.
            preferencesRepository.emit(
                AppPreferences(themeMode = AppThemeMode.SYSTEM, defaultCurrency = Currency.SAR)
            )
            runCurrent()
            assertEquals(Currency.SAR, viewModel.uiState.value.defaultCurrency)

            preferencesRepository.themeUpdateError = null
            viewModel.selectThemeMode(AppThemeMode.DARK)
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.saveError)
            assertEquals(AppThemeMode.DARK, viewModel.uiState.value.themeMode)
        }

    @Test
    fun selectThemeModeRethrowsCancellationExceptionWithoutSettingError() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        preferencesRepository.emit(AppPreferences(themeMode = AppThemeMode.SYSTEM))
        runCurrent()

        preferencesRepository.themeUpdateError = CancellationException("cancelled")
        viewModel.selectThemeMode(AppThemeMode.LIGHT)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.saveError)
        assertNull(viewModel.uiState.value.activeOperation)
        assertEquals(AppThemeMode.SYSTEM, viewModel.uiState.value.themeMode)
    }

    @Test
    fun selectDefaultCurrencyUpdatesEgpSarAndUsdThroughRepository() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        preferencesRepository.emit(AppPreferences(defaultCurrency = Currency.EGP))
        runCurrent()

        viewModel.selectDefaultCurrency(Currency.SAR)
        advanceUntilIdle()
        assertEquals(Currency.SAR, viewModel.uiState.value.defaultCurrency)

        viewModel.selectDefaultCurrency(Currency.USD)
        advanceUntilIdle()
        assertEquals(Currency.USD, viewModel.uiState.value.defaultCurrency)

        viewModel.selectDefaultCurrency(Currency.EGP)
        advanceUntilIdle()
        assertEquals(Currency.EGP, viewModel.uiState.value.defaultCurrency)

        assertEquals(
            listOf(Currency.SAR, Currency.USD, Currency.EGP),
            preferencesRepository.currencyUpdates
        )
        assertNull(viewModel.uiState.value.saveError)
    }

    @Test
    fun selectDefaultCurrencyIsNoOpWhenSameCurrencyAlreadyObserved() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        preferencesRepository.emit(AppPreferences(defaultCurrency = Currency.USD))
        runCurrent()

        viewModel.selectDefaultCurrency(Currency.USD)
        advanceUntilIdle()

        assertTrue(preferencesRepository.currencyUpdates.isEmpty())
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun selectDefaultCurrencyFailureSetsErrorKeepsObservationActiveAndClearsOnSuccess() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            runCurrent()
            preferencesRepository.emit(AppPreferences(defaultCurrency = Currency.EGP))
            runCurrent()

            preferencesRepository.currencyUpdateError = IllegalStateException("write failed")
            viewModel.selectDefaultCurrency(Currency.USD)
            advanceUntilIdle()

            assertEquals(
                SettingsSaveError.DefaultCurrencyUpdateFailed,
                viewModel.uiState.value.saveError
            )
            assertEquals(Currency.EGP, viewModel.uiState.value.defaultCurrency)
            assertNull(viewModel.uiState.value.activeOperation)

            // Observation remains active after a failed write.
            preferencesRepository.emit(
                AppPreferences(themeMode = AppThemeMode.DARK, defaultCurrency = Currency.EGP)
            )
            runCurrent()
            assertEquals(AppThemeMode.DARK, viewModel.uiState.value.themeMode)

            preferencesRepository.currencyUpdateError = null
            viewModel.selectDefaultCurrency(Currency.USD)
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.saveError)
            assertEquals(Currency.USD, viewModel.uiState.value.defaultCurrency)
        }

    @Test
    fun overlappingUpdatesAreIgnoredUntilActiveOperationCompletes() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        preferencesRepository.themeUpdateGate = gate
        val viewModel = viewModel()
        runCurrent()
        preferencesRepository.emit(AppPreferences())
        runCurrent()

        viewModel.selectThemeMode(AppThemeMode.DARK)
        runCurrent()
        assertEquals(SettingsOperation.UPDATE_THEME_MODE, viewModel.uiState.value.activeOperation)
        // State does not report the new theme before the repository completes.
        assertEquals(AppThemeMode.SYSTEM, viewModel.uiState.value.themeMode)

        viewModel.selectDefaultCurrency(Currency.USD)
        viewModel.selectLanguage(AppLanguage.ARABIC)
        runCurrent()

        assertTrue(preferencesRepository.currencyUpdates.isEmpty())
        assertTrue(localeGateway.setCalls.isEmpty())

        gate.complete(Unit)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.activeOperation)
        assertEquals(AppThemeMode.DARK, viewModel.uiState.value.themeMode)
    }

    @Test
    fun clearErrorMethodsResetOnlyTheirRespectiveErrors() = runTest(dispatcher) {
        preferencesRepository.preferencesFlowOverride = flow {
            throw IllegalStateException("obs error")
        }
        val viewModel = viewModel()
        runCurrent()
        localeGateway.setError = IllegalStateException("save error")
        viewModel.selectLanguage(AppLanguage.ARABIC)
        advanceUntilIdle()

        assertEquals(SettingsObservationError.Unexpected, viewModel.uiState.value.observationError)
        assertEquals(SettingsSaveError.LanguageUpdateFailed, viewModel.uiState.value.saveError)

        viewModel.clearSaveError()
        assertNull(viewModel.uiState.value.saveError)
        assertEquals(SettingsObservationError.Unexpected, viewModel.uiState.value.observationError)

        viewModel.clearObservationError()
        assertNull(viewModel.uiState.value.observationError)
    }

    private fun viewModel(): SettingsViewModel = SettingsViewModel(
        preferencesRepository = preferencesRepository,
        appLanguageController = languageController
    )

    private class FakeAppLocaleGateway(
        var appLocaleTags: String = "en",
        private val deviceLocale: String = "en-US"
    ) : AppLocaleGateway {
        val setCalls = mutableListOf<String>()
        var setError: Throwable? = null

        override fun getApplicationLocaleTags(): String = appLocaleTags

        override fun setApplicationLocaleTags(languageTags: String) {
            setError?.let { throw it }
            setCalls += languageTags
            appLocaleTags = languageTags
        }

        override fun getDeviceLocaleTag(): String = deviceLocale
    }

    private class FakePreferencesRepository(
        private val languageController: AppLanguageController
    ) : PreferencesRepository {
        private val stream = MutableSharedFlow<AppPreferences>(replay = 1)
        private var currentPreferences = AppPreferences()

        var preferencesFlowOverride: Flow<AppPreferences>? = null
        var themeUpdateError: Throwable? = null
        var currencyUpdateError: Throwable? = null
        var themeUpdateGate: CompletableDeferred<Unit>? = null

        val themeUpdates = mutableListOf<AppThemeMode>()
        val currencyUpdates = mutableListOf<Currency>()

        override val preferences: Flow<AppPreferences>
            get() = preferencesFlowOverride ?: stream

        suspend fun emit(value: AppPreferences) {
            currentPreferences = value
            stream.emit(value)
        }

        override suspend fun updateThemeMode(mode: AppThemeMode) {
            themeUpdateGate?.await()
            themeUpdateError?.let { throw it }
            themeUpdates += mode
            currentPreferences = currentPreferences.copy(
                language = languageController.getActiveLanguage(),
                themeMode = mode
            )
            stream.emit(currentPreferences)
        }

        override suspend fun updateDefaultCurrency(currency: Currency) {
            currencyUpdateError?.let { throw it }
            currencyUpdates += currency
            currentPreferences = currentPreferences.copy(
                language = languageController.getActiveLanguage(),
                defaultCurrency = currency
            )
            stream.emit(currentPreferences)
        }
    }
}
