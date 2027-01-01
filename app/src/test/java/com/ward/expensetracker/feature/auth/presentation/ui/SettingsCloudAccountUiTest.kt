package com.ward.expensetracker.feature.auth.presentation.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.feature.auth.domain.model.AuthError
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.CloudAccountUser
import com.ward.expensetracker.feature.auth.domain.model.CloudAvailabilityUnavailableReason
import com.ward.expensetracker.feature.auth.presentation.viewmodel.AccountLinkDialogState
import com.ward.expensetracker.feature.auth.presentation.viewmodel.AuthDialogState
import com.ward.expensetracker.feature.auth.presentation.viewmodel.AuthDialogTab
import com.ward.expensetracker.feature.auth.presentation.viewmodel.CloudAccountUiState
import com.ward.expensetracker.feature.settings.presentation.ui.SettingsContent
import com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsUiState
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsCloudAccountUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "en")
    fun englishUnauthenticatedState_displaysLocalModeAndOptionalSignInActions() {
        var openSignInClicks = 0
        var googleClicks = 0

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    SettingsContent(
                        uiState = SettingsUiState(isLoading = false, hasObservedPreferences = true),
                        onBackClick = {},
                        onLanguageSelected = {},
                        onThemeModeSelected = {},
                        onDefaultCurrencySelected = {},
                        onRetryObservation = {},
                        onDismissSaveError = {},
                        cloudAccountSection = { enabled ->
                            SettingsCloudAccountSection(
                                uiState = CloudAccountUiState(
                                    sessionState = AuthSessionState.LocalOnly
                                ),
                                controlsEnabled = enabled,
                                onOpenEmailAuthClick = { openSignInClicks++ },
                                onContinueWithGoogleClick = { googleClicks++ },
                                onLinkGoogleClick = {},
                                onSendVerificationClick = {},
                                onRefreshStatusClick = {},
                                onSendPasswordResetClick = {},
                                onSignOutClick = {},
                                onDismissNotice = {},
                                onDismissError = {}
                            )
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Cloud Account").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Local mode (active)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_open_sign_in_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithTag("auth_continue_google_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        assertEquals(1, openSignInClicks)
        assertEquals(1, googleClicks)
    }

    @Test
    @Config(qualifiers = "en")
    fun englishUnavailableState_explainsOfflineLocalOperationGracefully() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    SettingsCloudAccountSection(
                        uiState = CloudAccountUiState(
                            sessionState = AuthSessionState.Unavailable(
                                CloudAvailabilityUnavailableReason.NOT_CONFIGURED
                            )
                        ),
                        controlsEnabled = true,
                        onOpenEmailAuthClick = {},
                        onContinueWithGoogleClick = {},
                        onLinkGoogleClick = {},
                        onSendVerificationClick = {},
                        onRefreshStatusClick = {},
                        onSendPasswordResetClick = {},
                        onSignOutClick = {},
                        onDismissNotice = {},
                        onDismissError = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("auth_unavailable_content").assertIsDisplayed()
        composeRule.onNodeWithText("Cloud sign-in unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("Local mode (active)").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicSignedInAndAccountLinkDialog_renderRtlWithCleanEmailDescriptions() {
        val email = "ward.user@example.com"
        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SettingsCloudAccountSection(
                        uiState = CloudAccountUiState(
                            sessionState = AuthSessionState.Authenticated(
                                CloudAccountUser(
                                    uid = "uid-1",
                                    email = email,
                                    displayName = "Ward",
                                    isEmailVerified = false,
                                    providers = setOf(AuthProviderType.EMAIL_PASSWORD)
                                )
                            )
                        ),
                        controlsEnabled = true,
                        onOpenEmailAuthClick = {},
                        onContinueWithGoogleClick = {},
                        onLinkGoogleClick = {},
                        onSendVerificationClick = {},
                        onRefreshStatusClick = {},
                        onSendPasswordResetClick = {},
                        onSignOutClick = {},
                        onDismissNotice = {},
                        onDismissError = {},
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("الحساب السحابي").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("الحساب السحابي متصل").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate(email)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_signed_in_email")
            .performScrollTo()
            .assert(contentDescriptionOmitsBidi(email))
        composeRule.onNodeWithTag("auth_provider_badge_email_password").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("البريد غير موثّق").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_send_verification_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_link_google_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_sign_out_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en")
    fun authDialogAndAccountLinkingDialogRenderExpectedControlsAndErrors() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    CloudAccountAuthDialog(
                        state = AuthDialogState(
                            isVisible = true,
                            tab = AuthDialogTab.CREATE_ACCOUNT,
                            authError = AuthError.NetworkError
                        ),
                        isBusy = false,
                        onSelectTab = {},
                        onEmailChanged = {},
                        onPasswordChanged = {},
                        onConfirmPasswordChanged = {},
                        onSubmitEmailAuth = {},
                        onContinueWithGoogle = {},
                        onDismiss = {}
                    )
                    AccountLinkingConflictDialog(
                        state = AccountLinkDialogState(
                            email = "conflict@example.com",
                            isEmailLocked = true
                        ),
                        isBusy = false,
                        onEmailChanged = {},
                        onPasswordChanged = {},
                        onConfirmLink = {},
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("auth_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_confirm_password_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_dialog_error_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_linking_conflict_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_link_locked_email")
            .performScrollTo()
            .assert(contentDescriptionOmitsBidi("conflict@example.com"))
        composeRule.onNodeWithTag("auth_link_confirm_button").assertIsDisplayed()
    }

    private fun contentDescriptionOmitsBidi(expected: String): SemanticsMatcher =
        SemanticsMatcher("contentDescription equals '$expected' without bidi isolate chars") { node ->
            val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                .joinToString()
            cd == expected && !cd.contains('\u2066') && !cd.contains('\u2069')
        }
}
