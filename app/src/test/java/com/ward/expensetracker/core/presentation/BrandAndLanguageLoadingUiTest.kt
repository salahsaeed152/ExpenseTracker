package com.ward.expensetracker.core.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.ward.expensetracker.feature.settings.presentation.ui.LanguageSwitchLoadingOverlay
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrandAndLanguageLoadingUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "en")
    fun englishSplashScreen_rendersBrandLogoNameAndTagline() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ExpenseTrackerTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    BrandSplashScreen()
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(450L)

        composeRule.onNodeWithTag("brand_splash_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("brand_splash_logo").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("ExpenseTracker logo").assertIsDisplayed()
        composeRule.onNodeWithTag("brand_splash_title").assertIsDisplayed()
        composeRule.onNodeWithText("ExpenseTracker").assertIsDisplayed()
        composeRule.onNodeWithTag("brand_splash_tagline").assertIsDisplayed()
        composeRule.onNodeWithText("Track • Manage • Save").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicDarkSplashScreen_rendersLocalizedBrandingAndTagline() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ExpenseTrackerTheme(darkTheme = true) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    BrandSplashScreen()
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(450L)

        composeRule.onNodeWithTag("brand_splash_screen").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("شعار متتبع المصروفات").assertIsDisplayed()
        composeRule.onNodeWithText("متتبع المصروفات").assertIsDisplayed()
        composeRule.onNodeWithText("تتبّع • أدِر • ادّخر").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en")
    fun englishLightLanguageOverlay_displaysAnimatedCardElementsAndBlocksBackground() {
        var backgroundClicks by mutableIntStateOf(0)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ExpenseTrackerTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Button(
                            onClick = { backgroundClicks++ },
                            modifier = Modifier.testTag("underlying_action")
                        ) {
                            Text("Tap")
                        }
                        LanguageSwitchLoadingOverlay(visible = true)
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(300L)

        composeRule.onNodeWithTag("language_switch_loading_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("language_switch_loading_card").assertIsDisplayed()
        composeRule.onNodeWithTag("language_switch_circular_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("language_switch_loading_logo").assertIsDisplayed()
        composeRule.onNodeWithTag("language_switch_loading_message").assertIsDisplayed()
        composeRule.onNodeWithText("Changing Language...").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Changing application language").assertIsDisplayed()
        composeRule.onNodeWithTag("language_switch_linear_indicator").assertIsDisplayed()

        composeRule.onNodeWithTag("underlying_action").performClick()
        assertEquals(0, backgroundClicks)
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicDarkLanguageOverlay_rendersLocalizedMessageAndIndicators() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ExpenseTrackerTheme(darkTheme = true) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    LanguageSwitchLoadingOverlay(visible = true)
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(300L)

        composeRule.onNodeWithTag("language_switch_loading_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("language_switch_loading_card").assertIsDisplayed()
        composeRule.onNodeWithTag("language_switch_circular_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("language_switch_loading_logo").assertIsDisplayed()
        composeRule.onNodeWithText("جارٍ تغيير اللغة...").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("جارٍ تغيير لغة التطبيق").assertIsDisplayed()
        composeRule.onNodeWithTag("language_switch_linear_indicator").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en")
    fun hiddenLanguageOverlay_doesNotRenderInHierarchy() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                LanguageSwitchLoadingOverlay(visible = false)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("language_switch_loading_overlay").assertDoesNotExist()
    }
}
