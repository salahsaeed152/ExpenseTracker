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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import java.util.Locale

@Composable
fun AccountRow(
    account: AccountUiModel,
    onAccountSelected: (String) -> Unit,
    onAccountActions: (String) -> Unit,
    onRename: (AccountUiModel) -> Unit,
    onArchive: (AccountUiModel) -> Unit
) {
    var actionsExpanded by remember(account.id) { mutableStateOf(false) }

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
                Text(
                    text = "${account.type.name.lowercase().replaceFirstChar { it.titlecase(Locale.ROOT) }} · ${account.currencyCode}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box {
                TextButton(
                    onClick = {
                        actionsExpanded = true
                        onAccountActions(account.id)
                    },
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .semantics {
                            contentDescription = "More actions for ${account.name}"
                        }
                ) {
                    Text("More")
                }
                DropdownMenu(
                    expanded = actionsExpanded,
                    onDismissRequest = { actionsExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = {
                            actionsExpanded = false
                            onRename(account)
                        },
                        modifier = Modifier.semantics {
                            contentDescription = "Rename ${account.name}"
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Archive") },
                        onClick = {
                            actionsExpanded = false
                            onArchive(account)
                        },
                        modifier = Modifier.semantics {
                            contentDescription = "Archive ${account.name}"
                        }
                    )
                }
            }
        }
    }
}
