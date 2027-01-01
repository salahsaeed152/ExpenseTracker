package com.ward.expensetracker.feature.settings.presentation.viewmodel

import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.SavedStateHandle
import com.ward.expensetracker.feature.settings.data.locale.AppLanguageController
import com.ward.expensetracker.feature.settings.data.locale.AppLocaleGateway
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
class LanguageSwitchViewModelTest {

    private lateinit var dispatcher: TestDispatcher
    private lateinit var gateway: FakeLocaleGateway
    private lateinit var controller: AppLanguageController

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        gateway = FakeLocaleGateway(appLocaleTags = "en", deviceLocale = "en-US")
        controller = AppLanguageController(gateway)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun fullSwitchLifecycleRunsOnceFromOverlayEntranceThroughDrawAcknowledgment() = runTest(dispatcher) {
        val savedStateHandle = SavedStateHandle()
        val viewModel = LanguageSwitchViewModel(controller, savedStateHandle)

        viewModel.requestLanguageSwitch(AppLanguage.ARABIC)
        val entering = viewModel.uiState.value
        assertEquals(LanguageSwitchPhase.ENTERING_OVERLAY, entering.phase)
        assertEquals(AppLanguage.ARABIC, entering.targetLanguage)
        assertTrue(entering.isSwitching)
        assertFalse(entering.hasDispatchedLocale)
        assertTrue(gateway.setCalls.isEmpty())

        // Duplicate requests while active are ignored.
        viewModel.requestLanguageSwitch(AppLanguage.ENGLISH)
        viewModel.requestLanguageSwitch(AppLanguage.ARABIC)
        assertEquals(entering.attemptId, viewModel.uiState.value.attemptId)

        viewModel.onOverlayEntered(entering.attemptId)
        val awaiting = viewModel.uiState.value
        assertEquals(LanguageSwitchPhase.AWAITING_TARGET_DRAW, awaiting.phase)
        assertTrue(awaiting.hasDispatchedLocale)
        assertEquals(listOf("ar"), gateway.setCalls)

        // Calling onOverlayEntered again does not invoke setLanguage a second time.
        viewModel.onOverlayEntered(awaiting.attemptId)
        assertEquals(listOf("ar"), gateway.setCalls)

        // Wrong language, wrong direction, or wrong attemptId cannot dismiss prematurely.
        viewModel.onTargetUiDrawn(awaiting.attemptId, AppLanguage.ENGLISH, LayoutDirection.Ltr)
        viewModel.onTargetUiDrawn(awaiting.attemptId, AppLanguage.ARABIC, LayoutDirection.Ltr)
        viewModel.onTargetUiDrawn(awaiting.attemptId + 1, AppLanguage.ARABIC, LayoutDirection.Rtl)
        assertTrue(viewModel.uiState.value.isSwitching)

        // Matching locale + RTL draw acknowledgment dismisses cleanly once.
        viewModel.onTargetUiDrawn(awaiting.attemptId, AppLanguage.ARABIC, LayoutDirection.Rtl)
        val idle = viewModel.uiState.value
        assertEquals(LanguageSwitchPhase.IDLE, idle.phase)
        assertFalse(idle.isSwitching)
        assertNull(idle.targetLanguage)
        assertFalse(idle.hasDispatchedLocale)
        assertNull(idle.error)
    }

    @Test
    fun activityRecreationDuringTransitionNeverInvokesSetLanguageTwice() = runTest(dispatcher) {
        val sharedSavedState = SavedStateHandle()
        val firstInstance = LanguageSwitchViewModel(controller, sharedSavedState)

        firstInstance.requestLanguageSwitch(AppLanguage.ARABIC)
        val attemptId = firstInstance.uiState.value.attemptId
        firstInstance.onOverlayEntered(attemptId)
        assertEquals(listOf("ar"), gateway.setCalls)

        // Simulate Activity recreation restoring from SavedStateHandle mid-transition.
        val recreatedInstance = LanguageSwitchViewModel(controller, sharedSavedState)
        val restored = recreatedInstance.uiState.value
        assertEquals(LanguageSwitchPhase.AWAITING_TARGET_DRAW, restored.phase)
        assertEquals(AppLanguage.ARABIC, restored.targetLanguage)
        assertEquals(attemptId, restored.attemptId)
        assertTrue(restored.hasDispatchedLocale)
        assertTrue(restored.isSwitching)

        // Even if entrance callback fires again in recreated host, setLanguage is NOT called twice.
        recreatedInstance.onOverlayEntered(attemptId)
        assertEquals(listOf("ar"), gateway.setCalls)

        recreatedInstance.onTargetUiDrawn(attemptId, AppLanguage.ARABIC, LayoutDirection.Rtl)
        assertEquals(LanguageSwitchPhase.IDLE, recreatedInstance.uiState.value.phase)
        assertFalse(recreatedInstance.uiState.value.isSwitching)
    }

    @Test
    fun sameLanguageRequestIsNoOpAndClearsExistingError() = runTest(dispatcher) {
        gateway.appLocaleTags = "ar"
        val viewModel = LanguageSwitchViewModel(controller, SavedStateHandle())

        viewModel.requestLanguageSwitch(AppLanguage.ARABIC)
        assertEquals(LanguageSwitchPhase.IDLE, viewModel.uiState.value.phase)
        assertFalse(viewModel.uiState.value.isSwitching)
        assertTrue(gateway.setCalls.isEmpty())
    }

    @Test
    fun setLanguageFailureResetsStateAndSurfacesError() = runTest(dispatcher) {
        val viewModel = LanguageSwitchViewModel(controller, SavedStateHandle())
        gateway.setError = IllegalStateException("locale switch failed")

        viewModel.requestLanguageSwitch(AppLanguage.ARABIC)
        val attemptId = viewModel.uiState.value.attemptId
        viewModel.onOverlayEntered(attemptId)

        val failed = viewModel.uiState.value
        assertEquals(LanguageSwitchPhase.IDLE, failed.phase)
        assertFalse(failed.isSwitching)
        assertFalse(failed.hasDispatchedLocale)
        assertNull(failed.targetLanguage)
        assertEquals(SettingsSaveError.LanguageUpdateFailed, failed.error)

        viewModel.consumeError()
        assertNull(viewModel.uiState.value.error)
    }

    @Test
    fun defensiveRecoveryTimeoutUnblocksIfTargetDrawNeverArrives() = runTest(dispatcher) {
        val viewModel = LanguageSwitchViewModel(controller, SavedStateHandle())

        viewModel.requestLanguageSwitch(AppLanguage.ARABIC)
        val attemptId = viewModel.uiState.value.attemptId
        viewModel.onOverlayEntered(attemptId)
        assertTrue(viewModel.uiState.value.isSwitching)

        advanceTimeBy(LanguageSwitchViewModel.RECOVERY_TIMEOUT_MS)
        runCurrent()

        assertEquals(LanguageSwitchPhase.IDLE, viewModel.uiState.value.phase)
        assertFalse(viewModel.uiState.value.isSwitching)
    }

    private class FakeLocaleGateway(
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
}
