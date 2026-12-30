package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.formatDisplayNumericText
import com.ward.expensetracker.feature.accounts.presentation.ui.ltrIsolate

internal enum class NumericInputTarget {
    AMOUNT,
    RECEIVED_AMOUNT,
    TRANSFER_RATE,
    REPORTING_RATE,
    TRANSFER_FEE_AMOUNT,
    TRANSFER_FEE_REPORTING_RATE
}

internal fun stripBidiIsolateControls(text: String): String =
    text.replace("\u2066", "").replace("\u2069", "")

@Composable
internal fun NumericInputRowCard(
    label: String,
    value: String,
    prefix: String?,
    placeholder: String,
    helperText: String?,
    isActive: Boolean,
    error: String?,
    fieldTestTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    errorTestTag: String? = null
) {
    val locale = LocalLocale.current.platformLocale
    val displayValue = remember(value, placeholder, locale) {
        val raw = if (value.isEmpty()) placeholder else value
        formatDisplayNumericText(raw, locale)
    }
    val cardContentDescription = remember(label, value, placeholder, prefix) {
        val raw = if (value.isEmpty()) placeholder else value
        val cleanLabel = stripBidiIsolateControls(label)
        if (prefix != null) "$cleanLabel, $raw $prefix" else "$cleanLabel, $raw"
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
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .heightIn(min = 48.dp)
                .alpha(if (enabled) 1f else 0.65f)
                .clip(RoundedCornerShape(16.dp))
                .testTag(fieldTestTag)
                .semantics {
                    contentDescription = cardContentDescription
                    if (activeStateLabel != null) {
                        stateDescription = activeStateLabel
                    }
                }
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(if (isActive || error != null) 1.5.dp else 1.dp, borderColor)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                val valueMaxWidth = (maxWidth - 12.dp) * 0.55f
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            label,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (helperText != null) {
                            Text(
                                helperText,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Text(
                        text = when {
                            prefix != null -> ltrIsolate("$prefix $displayValue")
                            else -> ltrIsolate(displayValue)
                        },
                        color = if (value.isEmpty()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.End,
                        softWrap = true,
                        modifier = Modifier.widthIn(max = valueMaxWidth)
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
