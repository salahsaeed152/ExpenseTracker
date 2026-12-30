package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.formatDisplayNumericText
import com.ward.expensetracker.feature.accounts.presentation.ui.ltrIsolate

@Composable
internal fun AmountDisplaySection(
    label: String,
    amountText: String,
    currencyCode: String?,
    enabled: Boolean,
    isAddAccountEnabled: Boolean,
    isActive: Boolean,
    helperMessage: String?,
    showAddAccountAction: Boolean,
    onAddAccount: () -> Unit,
    error: String?,
    errorTestTag: String?,
    fieldTestTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalLocale.current.platformLocale
    val displayAmount = remember(amountText, locale) {
        val raw = amountText.ifEmpty { "0.00" }
        formatDisplayNumericText(raw, locale)
    }
    val amountContentDescription = remember(label, amountText, currencyCode) {
        val raw = amountText.ifEmpty { "0.00" }
        val cleanLabel = stripBidiIsolateControls(label)
        if (currencyCode != null) "$cleanLabel, $raw $currencyCode" else "$cleanLabel, $raw"
    }

    val activeStateLabel = if (isActive) {
        stringResource(R.string.add_transaction_numeric_field_active_state)
    } else {
        null
    }
    val borderColor = when {
        error != null -> MaterialTheme.colorScheme.error
        isActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val labelCd = if (currencyCode != null) {
            stringResource(
                R.string.add_transaction_amount_with_currency,
                label,
                currencyCode
            )
        } else {
            label
        }
        Text(
            text = if (currencyCode == null) {
                label
            } else {
                stringResource(
                    R.string.add_transaction_amount_with_currency,
                    label,
                    ltrIsolate(currencyCode)
                )
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.semantics {
                contentDescription = labelCd
            }
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .heightIn(min = 48.dp)
                .alpha(if (enabled) 1f else 0.65f)
                .clip(RoundedCornerShape(20.dp))
                .testTag(fieldTestTag)
                .semantics {
                    contentDescription = amountContentDescription
                    if (activeStateLabel != null) {
                        stateDescription = activeStateLabel
                    }
                }
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(if (isActive || error != null) 1.5.dp else 1.dp, borderColor)
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    val compactWidth = maxWidth < 300.dp
                    val amountFontSize = when {
                        displayAmount.length > 13 ||
                            (compactWidth && displayAmount.length > 9) -> 28.sp
                        displayAmount.length > 9 ||
                            (compactWidth && displayAmount.length > 7) -> 34.sp
                        else -> 44.sp
                    }
                    val amountLineHeight = (amountFontSize.value * 1.18f).sp
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        if (currencyCode != null) {
                            Text(
                                text = ltrIsolate(currencyCode),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(
                                    bottom = if (amountFontSize >= 40.sp) 6.dp else 3.dp
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = ltrIsolate(displayAmount),
                            color = if (amountText.isEmpty()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            fontSize = amountFontSize,
                            lineHeight = amountLineHeight,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            softWrap = true,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
            }
        }
        if (helperMessage != null) {
            Text(
                text = helperMessage,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("amount_entry_helper")
            )
            if (showAddAccountAction) {
                TextButton(
                    onClick = onAddAccount,
                    enabled = isAddAccountEnabled,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .testTag("add_account_from_transaction")
                ) {
                    Text(
                        text = stringResource(R.string.accounts_action_add),
                        color = if (isAddAccountEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .let { if (errorTestTag != null) it.testTag(errorTestTag) else it }
            )
        }
    }
}
