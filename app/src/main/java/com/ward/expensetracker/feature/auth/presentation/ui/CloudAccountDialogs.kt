package com.ward.expensetracker.feature.auth.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.feature.auth.presentation.viewmodel.AccountLinkDialogState
import com.ward.expensetracker.feature.auth.presentation.viewmodel.AuthDialogState
import com.ward.expensetracker.feature.auth.presentation.viewmodel.AuthDialogTab
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSize
import com.ward.expensetracker.ui.theme.AppSpacing

@Composable
fun CloudAccountAuthDialog(
    state: AuthDialogState,
    isBusy: Boolean,
    onSelectTab: (AuthDialogTab) -> Unit,
    onEmailChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onConfirmPasswordChanged: (String) -> Unit,
    onSubmitEmailAuth: () -> Unit,
    onContinueWithGoogle: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    val titleRes = when (state.tab) {
        AuthDialogTab.SIGN_IN -> R.string.auth_dialog_sign_in_title
        AuthDialogTab.CREATE_ACCOUNT -> R.string.auth_dialog_create_account_title
        AuthDialogTab.RESET_PASSWORD -> R.string.auth_dialog_reset_password_title
    }
    val submitLabelRes = when (state.tab) {
        AuthDialogTab.SIGN_IN -> R.string.auth_action_sign_in
        AuthDialogTab.CREATE_ACCOUNT -> R.string.auth_action_create_account
        AuthDialogTab.RESET_PASSWORD -> R.string.auth_action_send_reset
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        modifier = Modifier.testTag("auth_dialog"),
        shape = AppShapes.Dialog,
        title = {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
            ) {
                if (state.tab != AuthDialogTab.RESET_PASSWORD) {
                    val tabs = listOf(AuthDialogTab.SIGN_IN, AuthDialogTab.CREATE_ACCOUNT)
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            val tabLabelRes = when (tab) {
                                AuthDialogTab.SIGN_IN -> R.string.auth_action_sign_in
                                AuthDialogTab.CREATE_ACCOUNT -> R.string.auth_action_create_account
                                AuthDialogTab.RESET_PASSWORD -> R.string.auth_action_send_reset
                            }
                            SegmentedButton(
                                selected = state.tab == tab,
                                onClick = { onSelectTab(tab) },
                                enabled = !isBusy,
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = tabs.size
                                ),
                                modifier = Modifier
                                    .heightIn(min = AppSize.MinTouchTarget)
                                    .testTag("auth_tab_${tab.name.lowercase()}"),
                                label = {
                                    Text(
                                        text = stringResource(tabLabelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.auth_dialog_reset_password_helper),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = state.email,
                    onValueChange = onEmailChanged,
                    enabled = !isBusy,
                    singleLine = true,
                    label = { Text(stringResource(R.string.auth_field_email_label)) },
                    isError = state.emailError != null,
                    supportingText = state.emailError?.let { error ->
                        { Text(stringResource(error.messageRes())) }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = if (state.tab == AuthDialogTab.RESET_PASSWORD) {
                            ImeAction.Done
                        } else {
                            ImeAction.Next
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_email_input")
                )

                if (state.tab != AuthDialogTab.RESET_PASSWORD) {
                    OutlinedTextField(
                        value = state.password,
                        onValueChange = onPasswordChanged,
                        enabled = !isBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.auth_field_password_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                        isError = state.passwordError != null,
                        supportingText = when {
                            state.passwordError != null -> {
                                { Text(stringResource(state.passwordError.messageRes())) }
                            }
                            state.tab == AuthDialogTab.CREATE_ACCOUNT -> {
                                { Text(stringResource(R.string.auth_password_helper_min_length)) }
                            }
                            else -> null
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = if (state.tab == AuthDialogTab.CREATE_ACCOUNT) {
                                ImeAction.Next
                            } else {
                                ImeAction.Done
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_password_input")
                    )
                }

                if (state.tab == AuthDialogTab.CREATE_ACCOUNT) {
                    OutlinedTextField(
                        value = state.confirmPassword,
                        onValueChange = onConfirmPasswordChanged,
                        enabled = !isBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.auth_field_confirm_password_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                        isError = state.confirmPasswordError != null,
                        supportingText = state.confirmPasswordError?.let { error ->
                            { Text(stringResource(error.messageRes())) }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_confirm_password_input")
                    )
                }

                if (state.authError != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_dialog_error_banner"),
                        shape = AppShapes.Control,
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = stringResource(state.authError.messageRes()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .padding(AppSpacing.Intermediate)
                                .semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }

                if (state.tab == AuthDialogTab.SIGN_IN) {
                    TextButton(
                        onClick = { onSelectTab(AuthDialogTab.RESET_PASSWORD) },
                        enabled = !isBusy,
                        modifier = Modifier
                            .align(Alignment.End)
                            .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                            .testTag("auth_forgot_password_button")
                    ) {
                        Text(stringResource(R.string.auth_action_forgot_password))
                    }
                } else if (state.tab == AuthDialogTab.RESET_PASSWORD) {
                    TextButton(
                        onClick = { onSelectTab(AuthDialogTab.SIGN_IN) },
                        enabled = !isBusy,
                        modifier = Modifier
                            .align(Alignment.End)
                            .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                            .testTag("auth_back_to_sign_in_button")
                    ) {
                        Text(stringResource(R.string.auth_action_back_to_sign_in))
                    }
                }

                if (state.tab != AuthDialogTab.RESET_PASSWORD) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    OutlinedButton(
                        onClick = onContinueWithGoogle,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                            .testTag("auth_dialog_google_button")
                    ) {
                        Text(
                            text = stringResource(R.string.auth_action_continue_google),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmitEmailAuth,
                enabled = !isBusy,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("auth_dialog_submit_button")
            ) {
                if (isBusy) {
                    val progressCd = stringResource(R.string.auth_progress_cd)
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(AppSize.IconSmall)
                            .semantics { contentDescription = progressCd },
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(stringResource(submitLabelRes))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("auth_dialog_cancel_button")
            ) {
                Text(stringResource(R.string.auth_action_cancel))
            }
        }
    )
}

@Composable
fun AccountLinkingConflictDialog(
    state: AccountLinkDialogState,
    isBusy: Boolean,
    onEmailChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onConfirmLink: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        modifier = Modifier.testTag("auth_linking_conflict_dialog"),
        shape = AppShapes.Dialog,
        title = {
            Text(
                text = stringResource(R.string.auth_link_dialog_title),
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
            ) {
                val explanationRes = if (state.isEmailLocked && state.email.isNotBlank()) {
                    R.string.auth_link_dialog_message
                } else {
                    R.string.auth_link_dialog_message_unknown_email
                }
                Text(
                    text = stringResource(explanationRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (state.isEmailLocked && state.email.isNotBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppShapes.Control,
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AppSpacing.Intermediate),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ltrIsolate(state.email),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .semantics { contentDescription = state.email }
                                    .testTag("auth_link_locked_email")
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = state.email,
                        onValueChange = onEmailChanged,
                        enabled = !isBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.auth_field_email_label)) },
                        isError = state.emailError != null,
                        supportingText = state.emailError?.let { error ->
                            { Text(stringResource(error.messageRes())) }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_link_email_input")
                    )
                }

                OutlinedTextField(
                    value = state.password,
                    onValueChange = onPasswordChanged,
                    enabled = !isBusy,
                    singleLine = true,
                    label = { Text(stringResource(R.string.auth_field_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    isError = state.passwordError != null,
                    supportingText = state.passwordError?.let { error ->
                        { Text(stringResource(error.messageRes())) }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_link_password_input")
                )

                if (state.authError != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_link_dialog_error_banner"),
                        shape = AppShapes.Control,
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = stringResource(state.authError.messageRes()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .padding(AppSpacing.Intermediate)
                                .semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmLink,
                enabled = !isBusy,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("auth_link_confirm_button")
            ) {
                if (isBusy) {
                    val progressCd = stringResource(R.string.auth_progress_cd)
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(AppSize.IconSmall)
                            .semantics { contentDescription = progressCd },
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(stringResource(R.string.auth_action_verify_and_link))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("auth_link_cancel_button")
            ) {
                Text(stringResource(R.string.auth_action_cancel))
            }
        }
    )
}
