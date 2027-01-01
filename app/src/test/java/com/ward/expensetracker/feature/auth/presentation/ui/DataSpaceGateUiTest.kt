package com.ward.expensetracker.feature.auth.presentation.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.core.dataspace.DataSpaceError
import com.ward.expensetracker.core.dataspace.DataSpaceRecordCounts
import com.ward.expensetracker.core.dataspace.GuestDataSummary
import com.ward.expensetracker.core.dataspace.LocalDataSpaceId
import com.ward.expensetracker.core.session.AppSessionState
import com.ward.expensetracker.core.session.AppStartupFailure
import com.ward.expensetracker.core.session.GuestAccountNotice
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.CloudAccountUser
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataSpaceGateUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loadingScreenRendersInLightThemeWithoutTimeout() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ExpenseTrackerTheme(darkTheme = false) {
                DataSpaceLoadingScreen()
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("session_loading_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Preparing your workspace…").assertIsDisplayed()
    }

    @Test
    fun errorScreenShowsRetryAndSignOutOnlyForAuthenticatedSpaceErrors() {
        var retryClicks = 0
        var signOutClicks = 0
        val user = testUser()

        composeRule.setContent {
            ExpenseTrackerTheme {
                DataSpaceErrorScreen(
                    state = AppSessionState.Error(
                        failure = AppStartupFailure.SpaceOpenFailed(
                            targetId = LocalDataSpaceId.Account(user.uid),
                            error = DataSpaceError.DatabaseOpenFailed
                        ),
                        authSession = AuthSessionState.Authenticated(user)
                    ),
                    onRetry = { retryClicks++ },
                    onSignOutToLocal = { signOutClicks++ }
                )
            }
        }

        composeRule.onNodeWithTag("session_error_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("session_retry_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("session_sign_out_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(1, retryClicks)
        assertEquals(1, signOutClicks)
    }

    @Test
    fun guestLinkingPromptDisplaysRecordCountsErrorAndTriggersAllActions() {
        var moveClicks = 0
        var freshClicks = 0
        var signOutClicks = 0
        val user = testUser()

        composeRule.setContent {
            ExpenseTrackerTheme(darkTheme = true) {
                GuestLinkingPromptScreen(
                    state = AppSessionState.GuestLinkingPrompt(
                        targetUser = user,
                        guestSummary = GuestDataSummary(
                            hasUserAuthoredData = true,
                            counts = DataSpaceRecordCounts(
                                accounts = 2,
                                categories = 6,
                                openingBalances = 2,
                                transactions = 14,
                                initializationMarkers = 1
                            )
                        ),
                        error = DataSpaceError.VerificationFailed
                    ),
                    onMoveGuestData = { moveClicks++ },
                    onStartFresh = { freshClicks++ },
                    onSignOut = { signOutClicks++ }
                )
            }
        }

        composeRule.onNodeWithTag("guest_linking_prompt_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("guest_link_summary_card").assertIsDisplayed()
        composeRule.onNodeWithTag("guest_link_error_card").assertIsDisplayed()
        composeRule.onNodeWithTag("guest_link_move_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("guest_link_fresh_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("guest_link_sign_out_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(1, moveClicks)
        assertEquals(1, freshClicks)
        assertEquals(1, signOutClicks)
    }

    @Test
    @Config(qualifiers = "ar")
    fun guestNoticeDialogRendersInArabicRtlAndDismisses() {
        var dismissed = 0

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    GuestAccountNoticeDialog(
                        notice = GuestAccountNotice.EXISTING_ACCOUNT_GUEST_KEPT_SEPARATE,
                        onDismiss = { dismissed++ }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("guest_account_notice_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("guest_account_notice_dismiss")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(1, dismissed)
    }

    private fun testUser(): CloudAccountUser = CloudAccountUser(
        uid = "uid-ui-test",
        email = "ward@example.com",
        displayName = "Ward",
        isEmailVerified = true,
        providers = setOf(AuthProviderType.EMAIL_PASSWORD)
    )
}
