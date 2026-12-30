package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.formatDisplayNumericText

sealed interface NumericKeypadKey {
    data class Digit(val digit: Char) : NumericKeypadKey
    data object Decimal : NumericKeypadKey
    data object Backspace : NumericKeypadKey
}

fun applyNumericKeypadKey(
    current: String,
    key: NumericKeypadKey,
    maxDecimalPlaces: Int
): String = when (key) {
    NumericKeypadKey.Backspace -> current.dropLast(1)
    NumericKeypadKey.Decimal -> when {
        '.' in current -> current
        current.isEmpty() -> "0."
        else -> "$current."
    }
    is NumericKeypadKey.Digit -> {
        require(key.digit in '0'..'9') { "Unsupported keypad digit: ${key.digit}" }
        when {
            current == "0" -> key.digit.toString()
            '.' in current -> {
                val decimalCount = current.substringAfter('.').length
                if (decimalCount >= maxDecimalPlaces) current else current + key.digit
            }
            else -> current + key.digit
        }
    }
}

@Composable
fun NumericKeypad(
    onKeyPressed: (NumericKeypadKey) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    activeTargetStateDescription: String? = null
) {
    val rows = listOf(
        listOf(
            NumericKeypadKey.Digit('1'),
            NumericKeypadKey.Digit('2'),
            NumericKeypadKey.Digit('3')
        ),
        listOf(
            NumericKeypadKey.Digit('4'),
            NumericKeypadKey.Digit('5'),
            NumericKeypadKey.Digit('6')
        ),
        listOf(
            NumericKeypadKey.Digit('7'),
            NumericKeypadKey.Digit('8'),
            NumericKeypadKey.Digit('9')
        ),
        listOf(
            NumericKeypadKey.Decimal,
            NumericKeypadKey.Digit('0'),
            NumericKeypadKey.Backspace
        )
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .testTag("numeric_keypad")
                .semantics {
                    if (!activeTargetStateDescription.isNullOrBlank()) {
                        stateDescription = activeTargetStateDescription
                    }
                },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { key ->
                        KeypadButton(
                            key = key,
                            enabled = enabled,
                            onClick = { onKeyPressed(key) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeypadButton(
    key: NumericKeypadKey,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalLocale.current.platformLocale
    val (label, tag, description) = when (key) {
        is NumericKeypadKey.Digit -> Triple(
            formatDisplayNumericText(key.digit.toString(), locale),
            "keypad_key_${key.digit}",
            key.digit.toString()
        )
        NumericKeypadKey.Decimal -> Triple(
            formatDisplayNumericText(".", locale),
            "keypad_key_dot",
            stringResource(R.string.keypad_decimal_cd)
        )
        NumericKeypadKey.Backspace -> Triple(
            "⌫",
            "keypad_key_backspace",
            stringResource(R.string.keypad_backspace_cd)
        )
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .testTag(tag)
            .semantics { contentDescription = description }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = if (key is NumericKeypadKey.Backspace) {
                Modifier.clearAndSetSemantics {}
            } else {
                Modifier.semantics { hideFromAccessibility() }
            }
        )
    }
}
