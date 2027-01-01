package com.ward.expensetracker

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.View
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.ward.expensetracker.core.presentation.BrandSplashScreen
import com.ward.expensetracker.feature.settings.data.locale.AppLanguageController
import com.ward.expensetracker.feature.settings.data.locale.AppLocaleGateway
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import com.ward.expensetracker.feature.settings.presentation.viewmodel.LanguageSwitchPhase
import com.ward.expensetracker.feature.settings.presentation.viewmodel.LanguageSwitchViewModel
import com.ward.expensetracker.navigation.LocaleSwitchOverlayHost
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class MainActivitySplashAndLocaleTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(sdk = [36])
    fun manifestConfiguresStartingSplashThemeAndLocaleConfigChanges() {
        val context = ApplicationProvider.getApplicationContext<ExpenseTrackerApplication>()
        val activityInfo = context.packageManager.getActivityInfo(
            ComponentName(context, MainActivity::class.java),
            0
        )

        assertEquals(R.style.Theme_ExpenseTracker_Starting, activityInfo.themeResource)
        assertTrue(
            "Expected MainActivity configChanges to include CONFIG_LOCALE",
            (activityInfo.configChanges and ActivityInfo.CONFIG_LOCALE) != 0
        )
        assertTrue(
            "Expected MainActivity configChanges to include CONFIG_LAYOUT_DIRECTION",
            (activityInfo.configChanges and ActivityInfo.CONFIG_LAYOUT_DIRECTION) != 0
        )
    }

    @Test
    @Config(sdk = [36])
    fun splashThemeResourcesResolveOnApi36AndLegacySplashDrawableResolves() {
        val context = ApplicationProvider.getApplicationContext<ExpenseTrackerApplication>()
        assertNotEquals(0, context.resources.getColor(R.color.splash_background_teal, null))
        val markDrawable = context.getDrawable(R.drawable.ic_splash_brand_mark)
        val launchBgDrawable = context.getDrawable(R.drawable.bg_launch_splash)
        assertTrue(markDrawable != null)
        assertTrue(launchBgDrawable != null)
    }

    @Test
    @Config(sdk = [30])
    fun splashResourcesResolveCleanlyOnPreAndroid12() {
        val context = ApplicationProvider.getApplicationContext<ExpenseTrackerApplication>()
        val launchBgDrawable = context.getDrawable(R.drawable.bg_launch_splash)
        assertTrue(launchBgDrawable != null)
    }

    @Test
    @Config(sdk = [36], qualifiers = "en")
    fun brandSplashScreenSignalsFirstFrameDrawnOnlyAfterDrawPass() {
        var firstFrameCalls by mutableIntStateOf(0)
        var hostView: View? = null
        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            hostView = LocalView.current
            ExpenseTrackerTheme {
                BrandSplashScreen(
                    onFirstFrameDrawn = { firstFrameCalls++ }
                )
            }
        }

        // Composition + layout alone do not count as drawn.
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        assertEquals(0, firstFrameCalls)

        // Trigger the actual Android Compose draw pass and drain the post-draw commit.
        performDrawPass(requireNotNull(hostView))
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        assertEquals(1, firstFrameCalls)
        composeRule.onNodeWithTag("brand_splash_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("brand_splash_logo").assertIsDisplayed()
        composeRule.onNodeWithTag("brand_splash_title").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "en")
    fun localeSwitchOverlayHostAcknowledgesRealDrawPassBetweenEnglishAndArabicOncePerSwitch() {
        val baseContext = ApplicationProvider.getApplicationContext<ExpenseTrackerApplication>()
        val baseConfig = Configuration(baseContext.resources.configuration)
        var activeLanguage by mutableStateOf(AppLanguage.ENGLISH)
        val appliedTags = mutableListOf<String>()
        var hostView: View? = null
        val gateway = object : AppLocaleGateway {
            override fun getApplicationLocaleTags(): String = activeLanguage.languageTag
            override fun setApplicationLocaleTags(languageTags: String) {
                appliedTags += languageTags
                activeLanguage = AppLanguage.fromLanguageTag(languageTags)
            }
            override fun getDeviceLocaleTag(): String = "en-US"
        }
        val viewModel = LanguageSwitchViewModel(AppLanguageController(gateway), SavedStateHandle())

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            hostView = LocalView.current
            val switchState by viewModel.uiState.collectAsStateWithLifecycle()
            val config = remember(activeLanguage) {
                Configuration(baseConfig).apply {
                    val locale = Locale.forLanguageTag(activeLanguage.languageTag)
                    setLocale(locale)
                    setLayoutDirection(locale)
                }
            }
            val layoutDirection = if (activeLanguage == AppLanguage.ARABIC) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }
            val localizedContext = remember(config) {
                baseContext.createConfigurationContext(config)
            }

            ExpenseTrackerTheme {
                CompositionLocalProvider(
                    LocalConfiguration provides config,
                    LocalLayoutDirection provides layoutDirection
                ) {
                    LocaleSwitchOverlayHost(
                        languageSwitchState = switchState,
                        onLanguageOverlayEntered = viewModel::onOverlayEntered,
                        onTargetLocaleDrawn = viewModel::onTargetUiDrawn
                    ) {
                        Text(
                            text = localizedContext.getString(R.string.settings_title),
                            modifier = Modifier.testTag("localized_marker")
                        )
                    }
                }
            }
        }

        // 1. Trigger EN -> AR switch
        viewModel.requestLanguageSwitch(AppLanguage.ARABIC)
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(LanguageSwitchPhase.ENTERING_OVERLAY, viewModel.uiState.value.phase)

        // Complete 160ms fade-in -> dispatches setApplicationLocaleTags("ar") once
        // and recomposes Arabic + RTL underneath. Before draw runs, overlay remains active.
        composeRule.mainClock.advanceTimeBy(220L)
        composeRule.waitForIdle()
        assertEquals(listOf("ar"), appliedTags)
        assertEquals(AppLanguage.ARABIC, activeLanguage)
        assertEquals(LanguageSwitchPhase.AWAITING_TARGET_DRAW, viewModel.uiState.value.phase)
        composeRule.onNodeWithTag("language_switch_loading_overlay").assertIsDisplayed()

        // Execute draw pass for localized content -> drawWithContent + hostView.post completes ->
        // onTargetUiDrawn fires automatically!
        performDrawPass(requireNotNull(hostView))
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        assertEquals(LanguageSwitchPhase.IDLE, viewModel.uiState.value.phase)
        assertFalse(viewModel.uiState.value.isSwitching)

        // Allow 200ms fade-out exit animation to complete cleanly.
        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("language_switch_loading_overlay").assertDoesNotExist()
        composeRule.onNodeWithText("الإعدادات").assertIsDisplayed()

        // 2. Trigger AR -> EN switch cleanly as well
        viewModel.requestLanguageSwitch(AppLanguage.ENGLISH)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(220L)
        composeRule.waitForIdle()
        assertEquals(listOf("ar", "en"), appliedTags)
        assertEquals(AppLanguage.ENGLISH, activeLanguage)
        assertEquals(LanguageSwitchPhase.AWAITING_TARGET_DRAW, viewModel.uiState.value.phase)

        performDrawPass(requireNotNull(hostView))
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        assertEquals(LanguageSwitchPhase.IDLE, viewModel.uiState.value.phase)

        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("language_switch_loading_overlay").assertDoesNotExist()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36])
    fun mainActivityColdLaunchShowsSplashOnceAndRecreationSkipsSplash() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java)
            .setup()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()

        val rootView = activity.window.decorView
        assertTrue(
            "Expected BrandSplashScreen on cold launch (savedInstanceState == null)",
            hasComposeTestTag(rootView, "brand_splash_screen")
        )
        performDrawPass(rootView)
        shadowOf(Looper.getMainLooper()).idle()

        // Simulate state save + Activity recreation (savedInstanceState != null).
        val savedState = Bundle()
        controller.saveInstanceState(savedState).pause().stop().destroy()

        val recreatedController = org.robolectric.Robolectric.buildActivity(MainActivity::class.java)
            .setup(savedState)
        shadowOf(Looper.getMainLooper()).idle()

        val recreatedDecor = recreatedController.get().window.decorView
        assertFalse(
            "Expected BrandSplashScreen NOT to reappear on recreated launch (savedInstanceState != null)",
            hasComposeTestTag(recreatedDecor, "brand_splash_screen")
        )
        recreatedController.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [30])
    fun mainActivityPreAndroid12ColdLaunchShowsBrandSplashCleanly() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java)
            .setup()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(hasComposeTestTag(controller.get().window.decorView, "brand_splash_screen"))
        controller.pause().stop().destroy()
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun hasComposeTestTag(root: View, tag: String): Boolean {
        val queue = ArrayDeque<View>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (current is androidx.compose.ui.platform.ViewRootForTest) {
                val nodeQueue = ArrayDeque<androidx.compose.ui.semantics.SemanticsNode>()
                nodeQueue.add(current.semanticsOwner.unmergedRootSemanticsNode)
                while (nodeQueue.isNotEmpty()) {
                    val node = nodeQueue.removeFirst()
                    if (node.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { "" } == tag) {
                        return true
                    }
                    node.children.forEach { nodeQueue.add(it) }
                }
            }
            if (current is android.view.ViewGroup) {
                for (i in 0 until current.childCount) {
                    queue.add(current.getChildAt(i))
                }
            }
        }
        return false
    }

    private fun performDrawPass(view: View) {
        val width = view.width.coerceAtLeast(1080)
        val height = view.height.coerceAtLeast(1920)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
    }
}
