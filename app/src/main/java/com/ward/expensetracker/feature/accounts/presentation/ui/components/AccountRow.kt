package com.ward.expensetracker.feature.accounts.presentation.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.ui.labelRes
import com.ward.expensetracker.feature.accounts.presentation.ui.ltrIsolate

@Composable
fun AccountRow(
    account: AccountUiModel,
    canSetOpeningBalance: Boolean,
    onAccountSelected: (String) -> Unit,
    onAccountActions: (String) -> Unit,
    onSetOpeningBalance: (AccountUiModel) -> Unit,
    onRename: (AccountUiModel) -> Unit,
    onArchive: (AccountUiModel) -> Unit,
    onRestore: (AccountUiModel) -> Unit = {}
) {
    var actionsExpanded by remember(account.id) { mutableStateOf(false) }
    val isArchived = account.archivedAt != null
    val showSetOpeningBalance = canSetOpeningBalance && !account.hasOpeningBalance && !isArchived
    val setOpeningBalanceCd = stringResource(
        R.string.accounts_action_set_opening_balance_cd,
        account.name
    )
    val moreActionsCd = stringResource(R.string.accounts_action_more_cd, account.name)
    val renameCd = stringResource(R.string.accounts_action_rename_cd, account.name)
    val archiveCd = stringResource(R.string.accounts_action_archive_cd, account.name)
    val restoreCd = stringResource(R.string.accounts_action_restore)
    val accountTypeLabel = stringResource(account.type.labelRes())
    val locale = LocalLocale.current.platformLocale
    val currentBalanceText = remember(
        account.currentBalance,
        account.currentBalanceDisplay,
        locale
    ) {
        account.currentBalance?.let { money ->
            MoneyFormatter.format(
                minorUnits = money.minorUnits,
                currency = money.currency,
                locale = locale
            )
        } ?: account.currentBalanceDisplay
    }
    val openingBalanceText = remember(
        account.openingBalance,
        account.openingBalanceDisplay,
        locale
    ) {
        account.openingBalance?.let { money ->
            MoneyFormatter.format(
                minorUnits = money.minorUnits,
                currency = money.currency,
                locale = locale
            )
        } ?: account.openingBalanceDisplay
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        role = Role.Button,
                        onClick = { onAccountSelected(account.id) }
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = account.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                val metadataCd = "$accountTypeLabel · ${account.currencyCode}"
                Text(
                    text = "$accountTypeLabel · ${ltrIsolate(account.currencyCode)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics {
                        contentDescription = metadataCd
                    }
                )
                currentBalanceText?.let { balanceDisplay ->
                    val balanceCd = stringResource(
                        R.string.accounts_balance_label,
                        balanceDisplay
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(
                            R.string.accounts_balance_label,
                            ltrIsolate(balanceDisplay)
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics {
                            contentDescription = balanceCd
                        }
                    )
                }
                openingBalanceText?.let { openingBalanceDisplay ->
                    val openingBalanceCd = stringResource(
                        R.string.accounts_opening_balance_label,
                        openingBalanceDisplay
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(
                            R.string.accounts_opening_balance_label,
                            ltrIsolate(openingBalanceDisplay)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics {
                            contentDescription = openingBalanceCd
                        }
                    )
                }
            }

            Box {
                TextButton(
                    onClick = {
                        actionsExpanded = true
                        onAccountActions(account.id)
                    },
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .testTag("account_more_button_${account.id}")
                        .semantics {
                            contentDescription = moreActionsCd
                        }
                ) {
                    Text(stringResource(R.string.accounts_action_more))
                }
                DropdownMenu(
                    expanded = actionsExpanded,
                    onDismissRequest = { actionsExpanded = false }
                ) {
                    if (showSetOpeningBalance) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.accounts_action_set_opening_balance)) },
                            onClick = {
                                actionsExpanded = false
                                onSetOpeningBalance(account)
                            },
                            modifier = Modifier
                                .testTag("account_set_opening_balance_${account.id}")
                                .semantics {
                                    contentDescription = setOpeningBalanceCd
                                }
                        )
                    }
                    if (isArchived) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.accounts_action_restore)) },
                            onClick = {
                                actionsExpanded = false
                                onRestore(account)
                            },
                            modifier = Modifier
                                .testTag("account_restore_${account.id}")
                                .semantics {
                                    contentDescription = restoreCd
                                }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.accounts_action_rename)) },
                            onClick = {
                                actionsExpanded = false
                                onRename(account)
                            },
                            modifier = Modifier
                                .testTag("account_rename_${account.id}")
                                .semantics {
                                    contentDescription = renameCd
                                }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.accounts_action_archive)) },
                            onClick = {
                                actionsExpanded = false
                                onArchive(account)
                            },
                            modifier = Modifier.semantics {
                                contentDescription = archiveCd
                            }
                        )
                    }
                }
            }
        }
    }
}
