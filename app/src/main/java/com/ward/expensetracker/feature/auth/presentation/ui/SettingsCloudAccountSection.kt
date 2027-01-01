package com.ward.expensetracker.feature.auth.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.CloudAccountUser
import com.ward.expensetracker.feature.auth.domain.model.CloudAvailabilityUnavailableReason
import com.ward.expensetracker.feature.auth.presentation.viewmodel.CloudAccountUiState
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSize
import com.ward.expensetracker.ui.theme.AppSpacing

@Composable
fun SettingsCloudAccountSection(
    uiState: CloudAccountUiState,
    controlsEnabled: Boolean,
    onOpenEmailAuthClick: () -> Unit,
    onContinueWithGoogleClick: () -> Unit,
    onLinkGoogleClick: () -> Unit,
    onSendVerificationClick: () -> Unit,
    onRefreshStatusClick: () -> Unit,
    onSendPasswordResetClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onDismissNotice: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val actionsEnabled = controlsEnabled && !uiState.isBusy

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_cloud_account_section"),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
    ) {
        Text(
            text = stringResource(R.string.settings_section_cloud_account),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = AppSpacing.Compact)
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_cloud_account_card"),
            shape = AppShapes.Card,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppSpacing.Standard),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
            ) {
                when (val session = uiState.sessionState) {
                    is AuthSessionState.Authenticated -> AuthenticatedAccountContent(
                        user = session.user,
                        actionsEnabled = actionsEnabled,
                        onLinkGoogleClick = onLinkGoogleClick,
                        onSendVerificationClick = onSendVerificationClick,
                        onRefreshStatusClick = onRefreshStatusClick,
                        onSendPasswordResetClick = onSendPasswordResetClick,
                        onSignOutClick = onSignOutClick
                    )

                    is AuthSessionState.Unavailable -> UnavailableCloudContent(
                        reason = session.reason
                    )

                    AuthSessionState.Checking,
                    AuthSessionState.LocalOnly -> UnauthenticatedLocalContent(
                        actionsEnabled = actionsEnabled,
                        onOpenEmailAuthClick = onOpenEmailAuthClick,
                        onContinueWithGoogleClick = onContinueWithGoogleClick
                    )
                }

                if (uiState.isBusy) {
                    CloudAccountProgressRow()
                }

                val notice = uiState.statusNotice
                if (notice != null) {
                    CloudAccountStatusBanner(
                        message = stringResource(notice.messageRes()),
                        isError = false,
                        testTag = "auth_status_notice_banner",
                        onDismiss = onDismissNotice
                    )
                }

                val error = uiState.sectionError
                if (error != null) {
                    CloudAccountStatusBanner(
                        message = stringResource(error.messageRes()),
                        isError = true,
                        testTag = "auth_section_error_banner",
                        onDismiss = onDismissError
                    )
                }
            }
        }
    }
}

@Composable
private fun UnauthenticatedLocalContent(
    actionsEnabled: Boolean,
    onOpenEmailAuthClick: () -> Unit,
    onContinueWithGoogleClick: () -> Unit
) {
    val cloudIcon = remember { cloudOutlineVector() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_local_mode_content"),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
        ) {
            Box(
                modifier = Modifier
                    .size(AppSize.IconBadgeContainer)
                    .clip(AppShapes.Control)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = cloudIcon,
                    contentDescription = null,
                    modifier = Modifier.size(AppSize.IconStandard),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            Surface(
                shape = AppShapes.Badge,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.testTag("auth_mode_badge")
            ) {
                Text(
                    text = stringResource(R.string.auth_mode_badge_local),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(
                        horizontal = AppSpacing.Small,
                        vertical = AppSpacing.Compact
                    )
                )
            }
        }

        Text(
            text = stringResource(R.string.auth_local_mode_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text(
            text = stringResource(R.string.auth_cloud_sync_future_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
        ) {
            Button(
                onClick = onOpenEmailAuthClick,
                enabled = actionsEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("auth_open_sign_in_button")
            ) {
                Text(
                    text = stringResource(R.string.auth_action_open_sign_in),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = onContinueWithGoogleClick,
                enabled = actionsEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("auth_continue_google_button")
            ) {
                Text(
                    text = stringResource(R.string.auth_action_continue_google),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun UnavailableCloudContent(
    reason: CloudAvailabilityUnavailableReason
) {
    val cloudIcon = remember { cloudOutlineVector() }
    val messageRes = when (reason) {
        CloudAvailabilityUnavailableReason.NOT_CONFIGURED -> R.string.auth_unavailable_message
        CloudAvailabilityUnavailableReason.INITIALIZATION_FAILED ->
            R.string.auth_unavailable_init_failed_message
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_unavailable_content"),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
        ) {
            Box(
                modifier = Modifier
                    .size(AppSize.IconBadgeContainer)
                    .clip(AppShapes.Control)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = cloudIcon,
                    contentDescription = null,
                    modifier = Modifier.size(AppSize.IconStandard),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = AppShapes.Badge,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.testTag("auth_mode_badge")
            ) {
                Text(
                    text = stringResource(R.string.auth_mode_badge_local),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(
                        horizontal = AppSpacing.Small,
                        vertical = AppSpacing.Compact
                    )
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.Control,
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppSpacing.Intermediate),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
            ) {
                Text(
                    text = stringResource(R.string.auth_unavailable_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(messageRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthenticatedAccountContent(
    user: CloudAccountUser,
    actionsEnabled: Boolean,
    onLinkGoogleClick: () -> Unit,
    onSendVerificationClick: () -> Unit,
    onRefreshStatusClick: () -> Unit,
    onSendPasswordResetClick: () -> Unit,
    onSignOutClick: () -> Unit
) {
    val cloudIcon = remember { cloudOutlineVector() }
    val rawEmail = user.email?.takeIf { it.isNotBlank() }
    val hasEmailProvider = AuthProviderType.EMAIL_PASSWORD in user.providers
    val hasGoogleProvider = AuthProviderType.GOOGLE in user.providers

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_signed_in_content"),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
        ) {
            Box(
                modifier = Modifier
                    .size(AppSize.IconBadgeContainer)
                    .clip(AppShapes.Control)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = cloudIcon,
                    contentDescription = null,
                    modifier = Modifier.size(AppSize.IconStandard),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
            ) {
                Surface(
                    shape = AppShapes.Badge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.testTag("auth_mode_badge")
                ) {
                    Text(
                        text = stringResource(R.string.auth_mode_badge_signed_in),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(
                            horizontal = AppSpacing.Small,
                            vertical = AppSpacing.Compact
                        )
                    )
                }

                if (rawEmail != null) {
                    Text(
                        text = stringResource(R.string.auth_signed_in_as_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = ltrIsolate(rawEmail),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .semantics { contentDescription = rawEmail }
                            .testTag("auth_signed_in_email")
                    )
                }
            }
        }

        if (user.providers.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)) {
                Text(
                    text = stringResource(R.string.auth_providers_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
                ) {
                    user.providers.sortedBy { it.ordinal }.forEach { provider ->
                        Surface(
                            shape = AppShapes.Compact,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.testTag("auth_provider_badge_${provider.name.lowercase()}")
                        ) {
                            Text(
                                text = stringResource(provider.labelRes()),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(
                                    horizontal = AppSpacing.Small,
                                    vertical = AppSpacing.Compact
                                )
                            )
                        }
                    }

                    if (hasEmailProvider) {
                        val verifiedBadgeColor = if (user.isEmailVerified) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        }
                        val verifiedTextColor = if (user.isEmailVerified) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        }
                        val verifiedRes = if (user.isEmailVerified) {
                            R.string.auth_email_verified_badge
                        } else {
                            R.string.auth_email_unverified_badge
                        }
                        Surface(
                            shape = AppShapes.Compact,
                            color = verifiedBadgeColor,
                            modifier = Modifier.testTag("auth_email_verification_badge")
                        ) {
                            Text(
                                text = stringResource(verifiedRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = verifiedTextColor,
                                modifier = Modifier.padding(
                                    horizontal = AppSpacing.Small,
                                    vertical = AppSpacing.Compact
                                )
                            )
                        }
                    }
                }
            }
        }

        if (hasEmailProvider && !user.isEmailVerified) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small)
            ) {
                OutlinedButton(
                    onClick = onSendVerificationClick,
                    enabled = actionsEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                        .testTag("auth_send_verification_button")
                ) {
                    Text(
                        text = stringResource(R.string.auth_action_send_verification),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TextButton(
                    onClick = onRefreshStatusClick,
                    enabled = actionsEnabled,
                    modifier = Modifier
                        .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                        .testTag("auth_refresh_status_button")
                ) {
                    Text(
                        text = stringResource(R.string.auth_action_refresh_status),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
        ) {
            if (!hasGoogleProvider) {
                OutlinedButton(
                    onClick = onLinkGoogleClick,
                    enabled = actionsEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                        .testTag("auth_link_google_button")
                ) {
                    Text(
                        text = stringResource(R.string.auth_action_link_google),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (hasEmailProvider && rawEmail != null) {
                OutlinedButton(
                    onClick = onSendPasswordResetClick,
                    enabled = actionsEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                        .testTag("auth_signed_in_password_reset_button")
                ) {
                    Text(
                        text = stringResource(R.string.auth_action_send_password_reset),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = onSignOutClick,
                enabled = actionsEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("auth_sign_out_button")
            ) {
                Text(
                    text = stringResource(R.string.auth_action_sign_out),
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Text(
            text = stringResource(R.string.auth_sign_out_local_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text(
            text = stringResource(R.string.auth_cloud_sync_future_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CloudAccountProgressRow() {
    val progressCd = stringResource(R.string.auth_progress_cd)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_progress_row"),
        shape = AppShapes.Control,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppSpacing.Intermediate),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
        ) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(AppSize.IconSmall)
                    .semantics { contentDescription = progressCd },
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = stringResource(R.string.auth_progress_cd),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

@Composable
private fun CloudAccountStatusBanner(
    message: String,
    isError: Boolean,
    testTag: String,
    onDismiss: () -> Unit
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = AppShapes.Control,
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = AppSpacing.Standard,
                    end = AppSpacing.Small,
                    top = AppSpacing.Small,
                    bottom = AppSpacing.Small
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("${testTag}_dismiss_button")
            ) {
                Text(
                    text = stringResource(R.string.settings_action_dismiss),
                    color = contentColor
                )
            }
        }
    }
}

private fun cloudOutlineVector(): ImageVector = ImageVector.Builder(
    name = "CloudAccountOutline",
    defaultWidth = AppSize.IconStandard,
    defaultHeight = AppSize.IconStandard,
    viewportWidth = 24f,
    viewportHeight = 24f
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(19.35f, 10.04f)
        curveTo(18.67f, 6.59f, 15.64f, 4f, 12f, 4f)
        curveTo(9.11f, 4f, 6.6f, 5.64f, 5.35f, 8.04f)
        curveTo(2.34f, 8.36f, 0f, 10.91f, 0f, 14f)
        curveTo(0f, 17.31f, 2.69f, 20f, 6f, 20f)
        horizontalLineTo(19f)
        curveTo(21.76f, 20f, 24f, 17.76f, 24f, 15f)
        curveTo(24f, 12.36f, 21.95f, 10.22f, 19.35f, 10.04f)
        close()
        moveTo(19f, 18f)
        horizontalLineTo(6f)
        curveTo(3.79f, 18f, 2f, 16.21f, 2f, 14f)
        curveTo(2f, 11.95f, 3.53f, 10.24f, 5.56f, 10.03f)
        lineTo(6.63f, 9.92f)
        lineTo(7.13f, 8.97f)
        curveTo(8.08f, 7.14f, 9.94f, 6f, 12f, 6f)
        curveTo(14.62f, 6f, 16.88f, 7.86f, 17.39f, 10.43f)
        lineTo(17.69f, 11.93f)
        lineTo(19.22f, 12.04f)
        curveTo(20.78f, 12.14f, 22f, 13.45f, 22f, 15f)
        curveTo(22f, 16.65f, 20.65f, 18f, 19f, 18f)
        close()
    }
}.build()
