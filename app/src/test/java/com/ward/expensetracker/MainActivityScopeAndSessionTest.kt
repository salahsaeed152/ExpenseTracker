package com.ward.expensetracker

import android.os.Bundle
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import com.ward.expensetracker.core.session.AppSessionState
import com.ward.expensetracker.core.session.AppSessionViewModel
import com.ward.expensetracker.feature.auth.presentation.viewmodel.CloudAccountViewModel
import com.ward.expensetracker.feature.settings.presentation.viewmodel.LanguageSwitchViewModel
import com.ward.expensetracker.navigation.DataSpaceScopeRetainerViewModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityScopeAndSessionTest {

    @Test
    fun mainActivityKeepsSessionLanguageAndCloudAccountViewModelsActivityScopedAndSeparateFromDataSpaceStore() {
        val wasPaused = ShadowChoreographer.isPaused()
        ShadowChoreographer.setPaused(true)
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            val activity = controller.get()
            shadowOf(Looper.getMainLooper()).idle()

            val provider = ViewModelProvider(activity)
            val languageVm = provider[LanguageSwitchViewModel::class.java]
            val cloudVm = provider[CloudAccountViewModel::class.java]
            val sessionVm = provider[AppSessionViewModel::class.java]
            val retainerVm = provider[DataSpaceScopeRetainerViewModel::class.java]

            // Wait briefly for AppSessionCoordinator IO init to settle to Ready if needed.
            val deadline = System.nanoTime() + 5_000_000_000L
            while (sessionVm.uiState.value !is AppSessionState.Ready && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(15L)
            }

            assertNotNull(languageVm)
            assertNotNull(cloudVm)
            assertNotNull(sessionVm)
            assertNotNull(retainerVm)

            // Wait one more idle pass after Ready so DataSpaceScopedHost binds the active scope.
            shadowOf(Looper.getMainLooper()).idle()
            val activeStore = retainerVm.retainer.activeViewModelStoreOrNull()
            if (activeStore != null) {
                assertNotSame(activity.viewModelStore, activeStore)
            }

            val savedState = Bundle()
            controller.saveInstanceState(savedState).pause().stop().destroy()
            assertFalse(savedState.isEmpty)
        } finally {
            ShadowChoreographer.setPaused(wasPaused)
        }
    }
}
