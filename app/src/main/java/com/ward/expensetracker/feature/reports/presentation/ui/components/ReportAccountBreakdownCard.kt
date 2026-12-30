package com.ward.expensetracker.feature.reports.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.feature.accounts.presentation.ui.labelRes
import com.ward.expensetracker.feature.reports.domain.model.AccountPeriodSummary
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSpacing
import java.util.Locale

@Composable
internal fun ReportAccountBreakdownCard(
    accountSummaries: List<AccountPeriodSummary>,
    endDateLabel: String,
    balancesAvailable: Boolean,
    locale: Locale,
    modifier: Modifier = Modifier
) {
    val visibleAccounts = remember(accountSummaries) {
        accountSummaries.filter { account ->
            !account.isArchived ||
                account.periodTransactionCount > 0 ||
                (account.endOfPeriodBalance != null && account.endOfPeriodBalance.minorUnits != 0L)
        }
    }

    if (visibleAccounts.isEmpty()) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("reports_account_card"),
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
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)) {
                Text(
                    text = stringResource(R.string.reports_accounts_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (balancesAvailable) {
                        stringResource(R.string.reports_accounts_as_of_subtitle, endDateLabel)
                    } else {
                        stringResource(R.string.reports_accounts_flows_only_subtitle)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            visibleAccounts.forEachIndexed { index, account ->
                AccountBreakdownRow(
                    account = account,
                    endDateLabel = endDateLabel,
                    locale = locale
                )
                if (index < visibleAccounts.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountBreakdownRow(
    account: AccountPeriodSummary,
    endDateLabel: String,
    locale: Locale
) {
    val inflowText = remember(account.periodInflow, locale) {
        MoneyFormatter.format(account.periodInflow, locale, prefix = "+")
    }
    val outflowText = remember(account.periodOutflow, locale) {
        MoneyFormatter.format(account.periodOutflow, locale, prefix = "-")
    }
    val balanceText = remember(account.endOfPeriodBalance, locale) {
        account.endOfPeriodBalance?.let { MoneyFormatter.format(it, locale) }
    }
    val hasTransfers = account.periodTransferIn.minorUnits > 0L || account.periodTransferOut.minorUnits > 0L
    val transferInText = remember(account.periodTransferIn, locale) {
        if (account.periodTransferIn.minorUnits > 0L) {
            MoneyFormatter.format(account.periodTransferIn, locale, prefix = "+")
        } else {
            null
        }
    }
    val transferOutText = remember(account.periodTransferOut, locale) {
        if (account.periodTransferOut.minorUnits > 0L) {
            MoneyFormatter.format(account.periodTransferOut, locale, prefix = "-")
        } else {
            null
        }
    }

    val accountTitle = if (account.isArchived) {
        stringResource(R.string.transactions_category_archived_suffix, account.accountName)
    } else {
        account.accountName
    }
    val accountTypeLabel = stringResource(account.accountType.labelRes())
    val inflowInline = stringResource(R.string.reports_accounts_inflow_inline, ltrIsolate(inflowText))
    val outflowInline = stringResource(R.string.reports_accounts_outflow_inline, ltrIsolate(outflowText))
    val transfersCaption = if (hasTransfers) {
        val parts = listOfNotNull(transferInText?.let(::ltrIsolate), transferOutText?.let(::ltrIsolate))
            .joinToString(" · ")
        stringResource(R.string.reports_accounts_transfers_caption, parts)
    } else {
        null
    }
    val rowCd = if (balanceText != null) {
        stringResource(
            R.string.reports_accounts_row_cd_with_balance,
            accountTitle,
            accountTypeLabel,
            account.currency.code,
            balanceText,
            endDateLabel,
            inflowText,
            outflowText
        )
    } else {
        stringResource(
            R.string.reports_accounts_row_cd_flows_only,
            accountTitle,
            accountTypeLabel,
            account.currency.code,
            inflowText,
            outflowText
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = rowCd }
            .testTag("reports_account_row_${account.accountId}"),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
            ) {
                Text(
                    text = accountTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$accountTypeLabel · ${ltrIsolate(account.currency.code)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (balanceText != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = ltrIsolate(balanceText),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.reports_accounts_balance_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Standard),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
        ) {
            Text(
                text = inflowInline,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = outflowInline,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (transfersCaption != null) {
            Text(
                text = transfersCaption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("reports_account_transfers_${account.accountId}")
            )
        }
    }
}
