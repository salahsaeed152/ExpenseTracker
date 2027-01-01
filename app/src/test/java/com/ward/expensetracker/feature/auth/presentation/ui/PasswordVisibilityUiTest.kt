package com.ward.expensetracker.feature.auth.presentation.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.feature.auth.presentation.viewmodel.AccountLinkDialogState
import com.ward.expensetracker.feature.auth.presentation.viewmodel.AuthDialogState
import com.ward.expensetracker.feature.auth.presentation.viewmodel.AuthDialogTab
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PasswordVisibilityUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "en")
    fun signInPassword_hiddenByDefault_togglesVisibilityPreservingTextAndDoesNotSubmit() {
        var password by mutableStateOf("Secret#123")
        var submitCount = 0

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    CloudAccountAuthDialog(
                        state = AuthDialogState(
                            isVisible = true,
                            tab = AuthDialogTab.SIGN_IN,
                            email = "ward@example.com",
                            password = password
                        ),
                        isBusy = false,
                        onSelectTab = {},
                        onEmailChanged = {},
                        onPasswordChanged = { password = it },
                        onConfirmPasswordChanged = {},
                        onSubmitEmailAuth = { submitCount++ },
                        onContinueWithGoogle = {},
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Hidden by default with "Show password" accessibility label.
        composeRule.onNodeWithTag("auth_password_input")
            .performScrollTo()
            .assert(isPasswordMasked("Secret#123"))
        composeRule.onNodeWithTag("auth_password_visibility_toggle")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasContentDescription("Show password"))

        // Trailing icon sits on the right side in LTR and meets 48.dp touch target.
        val fieldBounds = composeRule.onNodeWithTag("auth_password_input").getUnclippedBoundsInRoot()
        val toggleNode = composeRule.onNodeWithTag("auth_password_visibility_toggle").fetchSemanticsNode()
        val toggleBounds = composeRule.onNodeWithTag("auth_password_visibility_toggle").getUnclippedBoundsInRoot()
        val touchWidthDp = with(composeRule.density) { toggleNode.touchBoundsInRoot.width.toDp() }
        val touchHeightDp = with(composeRule.density) { toggleNode.touchBoundsInRoot.height.toDp() }
        assertTrue("Toggle should be on trailing (right) side in LTR", toggleBounds.left >= fieldBounds.left + (fieldBounds.right - fieldBounds.left) / 2)
        assertTrue("Toggle touch width should be at least 48.dp, was $touchWidthDp", touchWidthDp >= 48.dp)
        assertTrue("Toggle touch height should be at least 48.dp, was $touchHeightDp", touchHeightDp >= 48.dp)

        // Tap once to reveal password without altering text or submitting.
        composeRule.onNodeWithTag("auth_password_visibility_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_password_input")
            .assert(isPasswordVisible("Secret#123"))
        composeRule.onNodeWithTag("auth_password_visibility_toggle")
            .assert(hasContentDescription("Hide password"))
        assertEquals("Secret#123", password)
        assertEquals(0, submitCount)

        // Tap again to hide password without altering text or submitting.
        composeRule.onNodeWithTag("auth_password_visibility_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_password_input")
            .assert(isPasswordMasked("Secret#123"))
        composeRule.onNodeWithTag("auth_password_visibility_toggle")
            .assert(hasContentDescription("Show password"))
        assertEquals("Secret#123", password)
        assertEquals(0, submitCount)
    }

    @Test
    @Config(qualifiers = "en")
    fun registrationPasswordFields_maintainIndependentVisibilityStates() {
        var password by mutableStateOf("FirstPass1")
        var confirmPassword by mutableStateOf("SecondPass")

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    CloudAccountAuthDialog(
                        state = AuthDialogState(
                            isVisible = true,
                            tab = AuthDialogTab.CREATE_ACCOUNT,
                            email = "ward@example.com",
                            password = password,
                            confirmPassword = confirmPassword
                        ),
                        isBusy = false,
                        onSelectTab = {},
                        onEmailChanged = {},
                        onPasswordChanged = { password = it },
                        onConfirmPasswordChanged = { confirmPassword = it },
                        onSubmitEmailAuth = {},
                        onContinueWithGoogle = {},
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Both start hidden.
        composeRule.onNodeWithTag("auth_password_input").performScrollTo().assert(isPasswordMasked("FirstPass1"))
        composeRule.onNodeWithTag("auth_confirm_password_input").performScrollTo().assert(isPasswordMasked("SecondPass"))

        // Reveal only main password -> confirm remains hidden.
        composeRule.onNodeWithTag("auth_password_visibility_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_password_input").performScrollTo().assert(isPasswordVisible("FirstPass1"))
        composeRule.onNodeWithTag("auth_confirm_password_input").performScrollTo().assert(isPasswordMasked("SecondPass"))

        // Reveal confirm password -> both visible, values untouched.
        composeRule.onNodeWithTag("auth_confirm_password_visibility_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_password_input").performScrollTo().assert(isPasswordVisible("FirstPass1"))
        composeRule.onNodeWithTag("auth_confirm_password_input").performScrollTo().assert(isPasswordVisible("SecondPass"))

        // Hide only main password -> confirm remains visible.
        composeRule.onNodeWithTag("auth_password_visibility_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_password_input").performScrollTo().assert(isPasswordMasked("FirstPass1"))
        composeRule.onNodeWithTag("auth_confirm_password_input").performScrollTo().assert(isPasswordVisible("SecondPass"))
        assertEquals("FirstPass1", password)
        assertEquals("SecondPass", confirmPassword)
    }

    @Test
    @Config(qualifiers = "en")
    fun reopeningAuthDialog_resetsPasswordVisibilityToHidden() {
        var isVisible by mutableStateOf(true)
        var password by mutableStateOf("MySecret99")

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    CloudAccountAuthDialog(
                        state = AuthDialogState(
                            isVisible = isVisible,
                            tab = AuthDialogTab.SIGN_IN,
                            password = password
                        ),
                        isBusy = false,
                        onSelectTab = {},
                        onEmailChanged = {},
                        onPasswordChanged = { password = it },
                        onConfirmPasswordChanged = {},
                        onSubmitEmailAuth = {},
                        onContinueWithGoogle = {},
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("auth_password_visibility_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_password_input").assert(isPasswordVisible("MySecret99"))

        // Close and reopen dialog -> must default to hidden again.
        composeRule.runOnIdle { isVisible = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { isVisible = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("auth_password_input").performScrollTo().assert(isPasswordMasked("MySecret99"))
        composeRule.onNodeWithTag("auth_password_visibility_toggle")
            .assert(hasContentDescription("Show password"))
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicAccountLinkingPassword_rendersTrailingToggleOnLeftWithArabicLabelsAndPreservesSubmit() {
        var password by mutableStateOf("")
        var confirmLinkClicks = 0

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AccountLinkingConflictDialog(
                        state = AccountLinkDialogState(
                            email = "ward@example.com",
                            password = password,
                            isEmailLocked = true
                        ),
                        isBusy = false,
                        onEmailChanged = {},
                        onPasswordChanged = { password = it },
                        onConfirmLink = { confirmLinkClicks++ },
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("auth_link_password_input")
            .performScrollTo()
            .performTextInput("LinkPass!42")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("auth_link_password_input")
            .assert(isPasswordMasked("LinkPass!42"))
            .assert(hasSelection(TextRange(11, 11)))
        composeRule.onNodeWithTag("auth_link_password_visibility_toggle")
            .assertIsDisplayed()
            .assert(hasContentDescription("إظهار كلمة المرور"))

        // In RTL, trailing end is on the left side of the field.
        val fieldBounds = composeRule.onNodeWithTag("auth_link_password_input").getUnclippedBoundsInRoot()
        val toggleBounds = composeRule.onNodeWithTag("auth_link_password_visibility_toggle").getUnclippedBoundsInRoot()
        assertTrue(
            "Toggle should be on trailing (left) side in RTL",
            toggleBounds.right <= fieldBounds.left + (fieldBounds.right - fieldBounds.left) / 2
        )

        // Toggle visible and verify Arabic hide label, unchanged text, preserved cursor, and no accidental submit.
        composeRule.onNodeWithTag("auth_link_password_visibility_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_link_password_input")
            .assert(isPasswordVisible("LinkPass!42"))
            .assert(hasSelection(TextRange(11, 11)))
        composeRule.onNodeWithTag("auth_link_password_visibility_toggle")
            .assert(hasContentDescription("إخفاء كلمة المرور"))
        assertEquals(0, confirmLinkClicks)

        // Explicit confirm button still works normally.
        composeRule.onNodeWithTag("auth_link_confirm_button").performClick()
        assertEquals(1, confirmLinkClicks)
    }

    private fun isPasswordMasked(expectedRaw: String): SemanticsMatcher =
        SemanticsMatcher("is password masked with raw input '$expectedRaw'") { node ->
            val editable = node.config.getOrElse(SemanticsProperties.EditableText) { AnnotatedString("") }.text
            val input = node.config.getOrElse(SemanticsProperties.InputText) { AnnotatedString("") }.text
            editable == "\u2022".repeat(expectedRaw.length) && input == expectedRaw
        }

    private fun isPasswordVisible(expectedRaw: String): SemanticsMatcher =
        SemanticsMatcher("is password visible with text '$expectedRaw'") { node ->
            val editable = node.config.getOrElse(SemanticsProperties.EditableText) { AnnotatedString("") }.text
            val input = node.config.getOrElse(SemanticsProperties.InputText) { AnnotatedString("") }.text
            editable == expectedRaw && input == expectedRaw
        }

    private fun hasSelection(expected: TextRange): SemanticsMatcher =
        SemanticsMatcher("has selection $expected") { node ->
            node.config.getOrElse(SemanticsProperties.TextSelectionRange) { TextRange.Zero } == expected
        }
}
