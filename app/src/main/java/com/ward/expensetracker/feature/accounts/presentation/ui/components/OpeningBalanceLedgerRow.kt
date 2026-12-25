package com.ward.expensetracker.feature.accounts.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerEntryUiModel
import com.ward.expensetracker.feature.accounts.presentation.ui.ltrIsolate
import com.ward.expensetracker.feature.transactions.presentation.ui.components.StatusBadge
import java.time.format.DateTimeFormatter

@Composable
fun OpeningBalanceLedgerRow(
    entry: AccountLedgerEntryUiModel.OpeningBalanceEntry,
    timeFormatter: DateTimeFormatter,
    modifier: Modifier = Modifier
) {
    val locale = LocalLocale.current.platformLocale
    val openingBalanceText = remember(entry.amount, locale) {
        val prefix = if (entry.amount.minorUnits > 0L) "+" else ""
        MoneyFormatter.format(entry.amount.minorUnits, entry.amount.currency, locale, prefix = prefix)
    } ?: entry.formattedAmount

    val timeText = timeFormatter.format(entry.entryTimestamp)
    val cd = stringResource(
        R.string.account_ledger_opening_balance_row_cd,
        openingBalanceText,
        entry.accountName
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .semantics {
                role = Role.Button
                contentDescription = cd
            }
            .testTag("account_ledger_opening_balance_row_${entry.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = stringResource(R.string.account_ledger_opening_balance_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${entry.accountName} · $timeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                StatusBadge(
                    text = stringResource(R.string.account_ledger_badge_opening_balance),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }

            Text(
                text = ltrIsolate(openingBalanceText),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    entry.isPositive -> MaterialTheme.colorScheme.primary
                    entry.isNegative -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1
            )
        }
    }
}
