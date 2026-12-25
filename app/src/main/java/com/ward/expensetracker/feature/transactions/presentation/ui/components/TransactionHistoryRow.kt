package com.ward.expensetracker.feature.transactions.presentation.ui.components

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.text.BidiFormatter
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.core.presentation.resolveCategoryName
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionAccountRef
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionCategoryRef
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryItemUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTitle
import com.ward.expensetracker.feature.transactions.presentation.model.TransferAccountPerspective
import java.time.Instant
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionHistoryRow(
    item: TransactionHistoryItemUiModel,
    timeFormatter: DateTimeFormatter,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val style = when (item) {
        is TransactionHistoryItemUiModel.Income -> RowVisualStyle(
            iconRes = R.drawable.ic_arrow_downward,
            iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
            iconTintColor = MaterialTheme.colorScheme.primary,
            amountColor = MaterialTheme.colorScheme.primary,
            typeDescription = stringResource(R.string.transactions_type_income)
        )

        is TransactionHistoryItemUiModel.Expense -> RowVisualStyle(
            iconRes = R.drawable.ic_arrow_upward,
            iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            iconTintColor = MaterialTheme.colorScheme.onSurfaceVariant,
            amountColor = MaterialTheme.colorScheme.onSurface,
            typeDescription = if (item.isTransferFee) {
                stringResource(R.string.transactions_type_transfer_fee)
            } else {
                stringResource(R.string.transactions_type_expense)
            }
        )

        is TransactionHistoryItemUiModel.Transfer -> RowVisualStyle(
            iconRes = R.drawable.ic_swap_horiz,
            iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            iconTintColor = MaterialTheme.colorScheme.secondary,
            amountColor = MaterialTheme.colorScheme.onSurface,
            typeDescription = stringResource(R.string.transactions_type_transfer)
        )
    }

    val categoryRef = when (item) {
        is TransactionHistoryItemUiModel.Income -> item.category
        is TransactionHistoryItemUiModel.Expense -> item.category
        is TransactionHistoryItemUiModel.Transfer -> null
    }
    val titleText = resolveTitleText(item.title, categoryRef)
    val accountLabel = when (item) {
        is TransactionHistoryItemUiModel.Income -> formatAccountLabel(item.destinationAccount)
        is TransactionHistoryItemUiModel.Expense -> formatAccountLabel(item.sourceAccount)
        is TransactionHistoryItemUiModel.Transfer -> {
            val bidi = BidiFormatter.getInstance()
            val src = bidi.unicodeWrap(formatAccountLabel(item.sourceAccount))
            val dst = bidi.unicodeWrap(formatAccountLabel(item.destinationAccount))
            stringResource(R.string.transactions_transfer_route, src, dst)
        }
    }
    val timeText = formatTime(item.occurredAt, timeFormatter)
    val locale = LocalLocale.current.platformLocale
    val primaryAmountText = remember(item, locale) {
        when (item) {
            is TransactionHistoryItemUiModel.Income -> MoneyFormatter.format(
                minorUnits = item.amount.minorUnits,
                currency = item.amount.currency,
                locale = locale,
                prefix = "+"
            )
            is TransactionHistoryItemUiModel.Expense -> MoneyFormatter.format(
                minorUnits = item.amount.minorUnits,
                currency = item.amount.currency,
                locale = locale,
                prefix = "-"
            )
            is TransactionHistoryItemUiModel.Transfer -> {
                when (item.accountPerspective) {
                    TransferAccountPerspective.OUTGOING -> MoneyFormatter.format(
                        minorUnits = item.sentAmount.minorUnits,
                        currency = item.sentAmount.currency,
                        locale = locale,
                        prefix = "-"
                    )
                    TransferAccountPerspective.INCOMING -> MoneyFormatter.format(
                        minorUnits = item.receivedAmount.minorUnits,
                        currency = item.receivedAmount.currency,
                        locale = locale,
                        prefix = "+"
                    )
                    TransferAccountPerspective.GLOBAL -> MoneyFormatter.format(
                        minorUnits = item.sentAmount.minorUnits,
                        currency = item.sentAmount.currency,
                        locale = locale
                    )
                }
            }
        }
    } ?: item.primaryAmountDisplay

    val rowContentDescription = stringResource(
        R.string.transactions_row_cd,
        titleText,
        primaryAmountText
    )

    val contentAlpha = if (item.isExcludedFromCalculations) 0.72f else 1f
    val amountDecoration = if (item.isExcludedFromCalculations) {
        TextDecoration.LineThrough
    } else {
        TextDecoration.None
    }

    Surface(
        onClick = { onClick(item.id) },
        color = Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .semantics {
                role = Role.Button
                contentDescription = rowContentDescription
            }
            .testTag("transaction_history_row_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(contentAlpha)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(style.iconContainerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(style.iconRes),
                    contentDescription = style.typeDescription,
                    tint = style.iconTintColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "$accountLabel · $timeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                item.note?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val showArchivedCategory = when (item) {
                    is TransactionHistoryItemUiModel.Income -> item.category?.isArchived == true
                    is TransactionHistoryItemUiModel.Expense -> item.category?.isArchived == true
                    is TransactionHistoryItemUiModel.Transfer -> false
                }
                val isActiveTransferFee =
                    item is TransactionHistoryItemUiModel.Expense &&
                        item.isTransferFee &&
                        !item.isExcludedFromCalculations

                if (item.isVoided || item.isExcludedByVoidedParentTransfer || isActiveTransferFee || showArchivedCategory) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (item.isVoided) {
                            StatusBadge(
                                text = stringResource(R.string.transactions_badge_voided),
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.testTag("transaction_badge_voided_${item.id}")
                            )
                        } else if (item.isExcludedByVoidedParentTransfer) {
                            StatusBadge(
                                text = stringResource(R.string.transactions_badge_excluded_parent),
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("transaction_badge_excluded_${item.id}")
                            )
                        }
                        if (isActiveTransferFee) {
                            StatusBadge(
                                text = stringResource(R.string.transactions_badge_fee),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        if (showArchivedCategory) {
                            val category = when (item) {
                                is TransactionHistoryItemUiModel.Income -> item.category
                                is TransactionHistoryItemUiModel.Expense -> item.category
                                is TransactionHistoryItemUiModel.Transfer -> null
                            }
                            if (category != null) {
                                StatusBadge(
                                    text = formatCategoryLabel(category),
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }



            val secondaryAmountText = remember(item, locale) {
                if (item is TransactionHistoryItemUiModel.Transfer && item.isCrossCurrency) {
                    val targetMoney = when (item.accountPerspective) {
                        TransferAccountPerspective.OUTGOING -> item.receivedAmount
                        TransferAccountPerspective.INCOMING -> item.sentAmount
                        TransferAccountPerspective.GLOBAL -> item.receivedAmount
                    }
                    MoneyFormatter.format(
                        minorUnits = targetMoney.minorUnits,
                        currency = targetMoney.currency,
                        locale = locale
                    )
                } else {
                    null
                }
            } ?: item.secondaryAmountDisplay

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = ltrIsolate(primaryAmountText),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.isExcludedFromCalculations) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        style.amountColor
                    },
                    textDecoration = amountDecoration,
                    maxLines = 1,
                    modifier = Modifier.semantics {
                        contentDescription = primaryAmountText
                    }
                )
                secondaryAmountText?.let { received ->
                    val secondaryDescription = stringResource(
                        R.string.transactions_transfer_secondary_amount,
                        received
                    )
                    Text(
                        text = stringResource(
                            R.string.transactions_transfer_secondary_amount,
                            ltrIsolate(received)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textDecoration = amountDecoration,
                        maxLines = 1,
                        modifier = Modifier.semantics {
                            contentDescription = secondaryDescription
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun resolveTitleText(
    title: TransactionHistoryTitle,
    category: TransactionCategoryRef? = null
): String = when (title) {
    is TransactionHistoryTitle.Resolved -> resolveCategoryName(category?.id, title.text)
    TransactionHistoryTitle.IncomeDefault -> stringResource(R.string.transactions_type_income)
    TransactionHistoryTitle.ExpenseDefault -> stringResource(R.string.transactions_type_expense)
    TransactionHistoryTitle.TransferDefault -> stringResource(R.string.transactions_type_transfer)
    TransactionHistoryTitle.TransferFee -> stringResource(R.string.transactions_type_transfer_fee)
    TransactionHistoryTitle.UnavailableCategory -> stringResource(R.string.transactions_unavailable_category)
}

@Composable
internal fun formatAccountLabel(account: TransactionAccountRef): String {
    val name = account.name ?: stringResource(R.string.transactions_unknown_account)
    return if (account.isArchived && account.name != null) {
        stringResource(R.string.transactions_account_archived_suffix, name)
    } else {
        name
    }
}

@Composable
internal fun formatCategoryLabel(category: TransactionCategoryRef): String = when {
    category.isMissing -> stringResource(R.string.transactions_unavailable_category)
    else -> {
        val localizedName = resolveCategoryName(category.id, category.name)
        if (category.isArchived) {
            stringResource(R.string.transactions_category_archived_suffix, localizedName)
        } else {
            localizedName
        }
    }
}

private fun formatTime(instant: Instant, formatter: DateTimeFormatter): String =
    formatter.format(instant)

private data class RowVisualStyle(
    val iconRes: Int,
    val iconContainerColor: Color,
    val iconTintColor: Color,
    val amountColor: Color,
    val typeDescription: String
)
