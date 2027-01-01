package com.ward.expensetracker.feature.auth.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.dataspace.LocalDataSpaceId
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.core.session.AppSessionState
import com.ward.expensetracker.core.session.AppStartupFailure
import com.ward.expensetracker.core.session.GuestAccountNotice
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSize
import com.ward.expensetracker.ui.theme.AppSpacing

private val GateContentMaxWidth = 520.dp

@Composable
fun DataSpaceLoadingScreen(
    modifier: Modifier = Modifier
) {
    val loadingCd = stringResource(R.string.session_loading_cd)
    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("session_loading_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(AppSpacing.Standard),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.widthIn(max = GateContentMaxWidth),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.semantics { contentDescription = loadingCd },
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.session_loading_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.session_loading_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun DataSpaceErrorScreen(
    state: AppSessionState.Error,
    onRetry: () -> Unit,
    onSignOutToLocal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val titleRes = when (val failure = state.failure) {
        is AppStartupFailure.MigrationFailed -> R.string.session_error_migration_title
        is AppStartupFailure.SpaceOpenFailed -> when (failure.targetId) {
            is LocalDataSpaceId.Account -> R.string.session_error_open_account_title
            LocalDataSpaceId.Guest -> R.string.session_error_open_guest_title
        }
        AppStartupFailure.SessionVerificationFailed -> R.string.session_error_verification_title
    }
    val bodyRes = when (val failure = state.failure) {
        is AppStartupFailure.MigrationFailed -> R.string.session_error_migration_body
        is AppStartupFailure.SpaceOpenFailed -> when (failure.targetId) {
            is LocalDataSpaceId.Account -> R.string.session_error_open_account_body
            LocalDataSpaceId.Guest -> R.string.session_error_open_guest_body
        }
        AppStartupFailure.SessionVerificationFailed -> R.string.session_error_verification_body
    }
    val showSignOutOption = state.authSession is AuthSessionState.Authenticated &&
        state.failure !is AppStartupFailure.MigrationFailed

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("session_error_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(AppSpacing.Standard),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = GateContentMaxWidth),
                shape = AppShapes.Card,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AppSpacing.Large),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
                ) {
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                    Text(
                        text = stringResource(bodyRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onRetry,
                        enabled = !state.isRetrying,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                            .testTag("session_retry_button")
                    ) {
                        if (state.isRetrying) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(AppSize.IconSmall),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(text = stringResource(R.string.session_action_retry))
                        }
                    }
                    if (showSignOutOption) {
                        OutlinedButton(
                            onClick = onSignOutToLocal,
                            enabled = !state.isRetrying,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                                .testTag("session_sign_out_button")
                        ) {
                            Text(text = stringResource(R.string.session_action_sign_out_local))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GuestLinkingPromptScreen(
    state: AppSessionState.GuestLinkingPrompt,
    onMoveGuestData: () -> Unit,
    onStartFresh: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val email = state.targetUser.email?.trim()?.takeIf { it.isNotEmpty() }
    val counts = state.guestSummary.counts

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("guest_linking_prompt_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(AppSpacing.Standard),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = GateContentMaxWidth),
                shape = AppShapes.Card,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AppSpacing.Large),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
                ) {
                    Text(
                        text = stringResource(R.string.guest_link_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (email != null) {
                            stringResource(R.string.guest_link_subtitle_with_email, ltrIsolate(email))
                        } else {
                            stringResource(R.string.guest_link_subtitle_generic)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guest_link_summary_card"),
                        shape = AppShapes.Card,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AppSpacing.Standard),
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
                        ) {
                            Text(
                                text = stringResource(R.string.guest_link_summary_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            SummaryCountRow(
                                label = stringResource(R.string.backup_preview_accounts_label),
                                count = counts.accounts
                            )
                            SummaryCountRow(
                                label = stringResource(R.string.backup_preview_categories_label),
                                count = counts.categories
                            )
                            SummaryCountRow(
                                label = stringResource(R.string.backup_preview_transactions_label),
                                count = counts.transactions
                            )
                            SummaryCountRow(
                                label = stringResource(R.string.backup_preview_opening_balances_label),
                                count = counts.openingBalances
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.guest_link_local_only_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (state.error != null) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("guest_link_error_card"),
                            shape = AppShapes.Card,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(AppSpacing.Standard),
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
                            ) {
                                Text(
                                    text = stringResource(R.string.guest_link_error_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                )
                                Text(
                                    text = stringResource(R.string.guest_link_error_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    if (state.inProgress) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("guest_link_progress_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(AppSize.IconSmall))
                            Text(
                                text = stringResource(R.string.guest_link_in_progress),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Button(
                        onClick = onMoveGuestData,
                        enabled = !state.inProgress,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                            .testTag("guest_link_move_button")
                    ) {
                        Text(text = stringResource(R.string.guest_link_action_move))
                    }

                    OutlinedButton(
                        onClick = onStartFresh,
                        enabled = !state.inProgress,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                            .testTag("guest_link_fresh_button")
                    ) {
                        Text(text = stringResource(R.string.guest_link_action_fresh))
                    }

                    Text(
                        text = stringResource(R.string.guest_link_fresh_helper),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(AppSpacing.Compact))

                    TextButton(
                        onClick = onSignOut,
                        enabled = !state.inProgress,
                        modifier = Modifier
                            .align(Alignment.End)
                            .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                            .testTag("guest_link_sign_out_button")
                    ) {
                        Text(text = stringResource(R.string.auth_action_sign_out))
                    }
                }
            }
        }
    }
}

@Composable
fun GuestAccountNoticeBanner(
    notice: GuestAccountNotice,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (titleRes, bodyRes) = when (notice) {
        GuestAccountNotice.GUEST_DATA_MOVED ->
            R.string.guest_notice_moved_title to R.string.guest_notice_moved_body
        GuestAccountNotice.FRESH_ACCOUNT_GUEST_KEPT ->
            R.string.guest_notice_fresh_title to R.string.guest_notice_fresh_body
        GuestAccountNotice.EXISTING_ACCOUNT_GUEST_KEPT_SEPARATE ->
            R.string.guest_notice_existing_kept_title to R.string.guest_notice_existing_kept_body
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("guest_account_notice_banner"),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppSpacing.Standard),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
        ) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                        .testTag("guest_account_notice_dismiss")
                ) {
                    Text(text = stringResource(R.string.guest_notice_action_dismiss))
                }
            }
        }
    }
}

@Composable
fun GuestAccountNoticeDialog(
    notice: GuestAccountNotice,
    onDismiss: () -> Unit
) {
    val (titleRes, bodyRes) = when (notice) {
        GuestAccountNotice.GUEST_DATA_MOVED ->
            R.string.guest_notice_moved_title to R.string.guest_notice_moved_body
        GuestAccountNotice.FRESH_ACCOUNT_GUEST_KEPT ->
            R.string.guest_notice_fresh_title to R.string.guest_notice_fresh_body
        GuestAccountNotice.EXISTING_ACCOUNT_GUEST_KEPT_SEPARATE ->
            R.string.guest_notice_existing_kept_title to R.string.guest_notice_existing_kept_body
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("guest_account_notice_dialog"),
        title = {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("guest_account_notice_dismiss")
            ) {
                Text(text = stringResource(R.string.guest_notice_action_dismiss))
            }
        }
    )
}

@Composable
private fun SummaryCountRow(
    label: String,
    count: Int
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = ltrIsolate(count.toString()),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
    }
}
