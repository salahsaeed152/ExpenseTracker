package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@Composable
internal fun TransactionDateAndNoteSection(
    occurredDate: LocalDate?,
    occurredTime: LocalTime?,
    defaultDate: LocalDate?,
    defaultTime: LocalTime?,
    occurredAtError: String?,
    enabled: Boolean,
    onOccurredDateSelected: (LocalDate) -> Unit,
    onOccurredTimeSelected: (LocalTime) -> Unit,
    onRefreshDefaultDateTime: () -> Unit,
    noteText: String,
    onNoteChanged: (String) -> Unit,
    onNoteFocusChanged: (Boolean) -> Unit,
    onClearFocus: () -> Unit,
    onOccurredAtPositioned: (LayoutCoordinates) -> Unit
) {
    val zoneId = remember { ZoneId.systemDefault() }
    val resolvedDefaultDate = remember(zoneId, occurredDate, defaultDate) {
        defaultDate ?: LocalDate.now(zoneId)
    }
    val resolvedDefaultTime = remember(zoneId, occurredTime, defaultTime) {
        defaultTime ?: LocalTime.now(zoneId).withSecond(0).withNano(0)
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(4.dp)) {
            TransactionDateTimeSection(
                displayDate = occurredDate ?: resolvedDefaultDate,
                displayTime = occurredTime ?: resolvedDefaultTime,
                error = occurredAtError,
                enabled = enabled,
                onDateSelected = onOccurredDateSelected,
                onTimeSelected = onOccurredTimeSelected,
                modifier = Modifier.onGloballyPositioned(onOccurredAtPositioned),
                onPickerOpen = onRefreshDefaultDateTime,
                todayProvider = { defaultDate ?: LocalDate.now(zoneId) }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            OutlinedTextField(
                value = noteText,
                onValueChange = onNoteChanged,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transaction_note")
                    .onFocusChanged { onNoteFocusChanged(it.isFocused) },
                label = {
                    Text(
                        stringResource(R.string.add_transaction_note_label),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    disabledBorderColor = Color.Transparent,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    disabledTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    cursorColor = MaterialTheme.colorScheme.primary
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onClearFocus() })
            )
        }
    }
}
