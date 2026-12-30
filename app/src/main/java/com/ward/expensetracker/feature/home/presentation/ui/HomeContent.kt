package com.ward.expensetracker.feature.home.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.text.BidiFormatter
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.core.presentation.formatWholeNumber
import com.ward.expensetracker.core.presentation.localizedDateFormatter
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.core.presentation.resolveCategoryName
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.ui.labelRes
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeCurrencyTotalUiModel
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeObservationError
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeTransactionAccountLabel
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeTransactionItemUiModel
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeTransactionTitle
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeTransactionType
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeUiState
import com.ward.expensetracker.ui.theme.AppSize
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun HomeContent(
    uiState: HomeUiState,
    onAddTransaction: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenTransactions: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onDismissCategoryWarning: () -> Unit,
    onDismissBalancesWarning: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {}
) {
    val locale = LocalLocale.current.platformLocale
    val zoneId = ZoneId.systemDefault()

    val dateFormatter = remember(locale, zoneId) {
        localizedDateFormatter(
            locale = locale,
            zoneId = zoneId,
            style = FormatStyle.LONG
        )
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background
    ) { contentPadding ->
        when {
            uiState.isLoading && !uiState.hasAnyContent -> {
                HomeLoadingState(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                )
            }

            uiState.observationError == HomeObservationError.ALL && !uiState.hasAnyContent -> {
                HomeFullErrorState(
                    onRetry = onRetry,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 16.dp,
                        bottom = 88.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    item(key = "header") {
                        HomeHeader(onOpenSettings = onOpenSettings)
                    }

                    item(key = "quick_actions") {
                        HomeQuickActions(
                            onAddTransaction = onAddTransaction,
                            onOpenAccounts = onOpenAccounts
                        )
                    }

                    uiState.observationError?.let { error ->
                        item(key = "observation_error") {
                            HomeErrorBanner(
                                message = observationErrorText(error),
                                onRetry = onRetry,
                                onDismiss = onDismissError,
                                bannerTestTag = "home_observation_error_banner",
                                retryTestTag = "home_banner_retry_button"
                            )
                        }
                    }

                    if (uiState.balancesUnavailable) {
                        item(key = "balances_error") {
                            HomeErrorBanner(
                                message = stringResource(R.string.home_error_balances),
                                onRetry = onRetry,
                                onDismiss = onDismissBalancesWarning,
                                bannerTestTag = "home_balances_error_banner",
                                retryTestTag = "home_balances_retry_button"
                            )
                        }
                    }

                    if (uiState.categoryLookupUnavailable) {
                        item(key = "category_warning") {
                            HomeInfoBanner(
                                message = stringResource(R.string.home_error_categories),
                                onDismiss = onDismissCategoryWarning
                            )
                        }
                    }

                    if (uiState.hasObservedBalances && uiState.currencyTotals.isNotEmpty()) {
                        item(key = "currency_totals_section") {
                            CurrencyTotalsSection(
                                totals = uiState.currencyTotals,
                                locale = locale
                            )
                        }
                    }

                    item(key = "accounts_section") {
                        ActiveAccountsSection(
                            accounts = uiState.activeAccounts,
                            hasObservedAccounts = uiState.hasObservedAccounts,
                            locale = locale,
                            onOpenAccounts = onOpenAccounts
                        )
                    }

                    item(key = "recent_transactions_section") {
                        RecentTransactionsSection(
                            transactions = uiState.recentTransactions,
                            hasObservedTransactions = uiState.hasObservedTransactions,
                            dateFormatter = dateFormatter,
                            locale = locale,
                            onAddTransaction = onAddTransaction,
                            onOpenTransactions = onOpenTransactions
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.home_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier.testTag("home_settings_button")
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_settings),
                contentDescription = stringResource(R.string.settings_action_open_cd),
                modifier = Modifier.size(AppSize.IconStandard),
                tint = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Composable
private fun HomeQuickActions(
    onAddTransaction: () -> Unit,
    onOpenAccounts: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(
            onClick = onAddTransaction,
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("home_add_transaction_button"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.home_quick_add_transaction),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        OutlinedButton(
            onClick = onOpenAccounts,
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("home_open_accounts_button"),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_accounts),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.home_quick_view_accounts),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CurrencyTotalsSection(
    totals: List<HomeCurrencyTotalUiModel>,
    locale: Locale
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_currency_totals_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.home_balances_section_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(R.string.home_balances_includes_archived),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                totals.forEachIndexed { index, total ->
                    val formattedTotal = remember(total.total, total.totalDisplay, locale) {
                        total.total?.let { money ->
                            MoneyFormatter.format(
                                minorUnits = money.minorUnits,
                                currency = money.currency,
                                locale = locale
                            )
                        } ?: total.totalDisplay
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("home_currency_total_${total.currencyCode}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = ltrIsolate(total.currencyCode),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .semantics { contentDescription = total.currencyCode }
                            )
                        }
                        Text(
                            text = ltrIsolate(formattedTotal),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.semantics { contentDescription = formattedTotal }
                        )
                    }
                    if (index < totals.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveAccountsSection(
    accounts: List<AccountUiModel>,
    hasObservedAccounts: Boolean,
    locale: Locale,
    onOpenAccounts: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.home_accounts_section_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            if (accounts.isNotEmpty()) {
                val formattedCount = remember(accounts.size, locale) {
                    formatWholeNumber(accounts.size, locale)
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.home_active_accounts_count,
                            accounts.size,
                            formattedCount
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
            TextButton(
                onClick = onOpenAccounts,
                modifier = Modifier.testTag("home_accounts_see_all")
            ) {
                Text(text = stringResource(R.string.home_accounts_see_all))
            }
        }

        if (!hasObservedAccounts) {
            return@Column
        }

        if (accounts.isEmpty()) {
            HomeEmptyCard(
                title = stringResource(R.string.home_accounts_empty_title),
                message = stringResource(R.string.home_accounts_empty_message),
                actionLabel = stringResource(R.string.home_accounts_empty_action),
                actionTestTag = "home_empty_accounts_action",
                onAction = onOpenAccounts
            )
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(end = 4.dp)
            ) {
                items(items = accounts, key = AccountUiModel::id) { account ->
                    HomeAccountCard(
                        account = account,
                        locale = locale,
                        onClick = onOpenAccounts
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeAccountCard(
    account: AccountUiModel,
    locale: Locale,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .widthIn(min = 152.dp, max = 212.dp)
            .testTag("home_account_card_${account.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_accounts),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = ltrIsolate(account.currencyCode),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .semantics { contentDescription = account.currencyCode }
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = account.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(account.type.labelRes()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val formattedBalance = remember(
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
            formattedBalance?.let { balanceDisplay ->
                Text(
                    text = ltrIsolate(balanceDisplay),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .semantics { contentDescription = balanceDisplay }
                        .testTag("home_account_balance_${account.id}")
                )
            }
        }
    }
}

@Composable
private fun RecentTransactionsSection(
    transactions: List<HomeTransactionItemUiModel>,
    hasObservedTransactions: Boolean,
    dateFormatter: DateTimeFormatter,
    locale: Locale,
    onAddTransaction: () -> Unit,
    onOpenTransactions: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.home_recent_transactions_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onOpenTransactions,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("home_transactions_see_all")
            ) {
                Text(text = stringResource(R.string.home_transactions_see_all))
            }
        }

        if (!hasObservedTransactions) {
            return@Column
        }

        if (transactions.isEmpty()) {
            HomeEmptyCard(
                title = stringResource(R.string.home_transactions_empty_title),
                message = stringResource(R.string.home_transactions_empty_message),
                actionLabel = stringResource(R.string.home_transactions_empty_action),
                actionTestTag = "home_empty_transactions_action",
                onAction = onAddTransaction
            )
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    transactions.forEachIndexed { index, transaction ->
                        RecentTransactionRow(
                            transaction = transaction,
                            dateText = formatDate(transaction.occurredAt, dateFormatter),
                            locale = locale
                        )
                        if (index < transactions.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentTransactionRow(
    transaction: HomeTransactionItemUiModel,
    dateText: String,
    locale: Locale
) {
    val (iconRes, iconContainerColor, iconTintColor, amountColor) = when (transaction.type) {
        HomeTransactionType.INCOME -> QuadStyle(
            iconRes = R.drawable.ic_arrow_downward,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            tintColor = MaterialTheme.colorScheme.primary,
            amountColor = MaterialTheme.colorScheme.primary
        )

        HomeTransactionType.EXPENSE -> QuadStyle(
            iconRes = R.drawable.ic_arrow_upward,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            tintColor = MaterialTheme.colorScheme.onSurfaceVariant,
            amountColor = MaterialTheme.colorScheme.onSurface
        )

        HomeTransactionType.TRANSFER -> QuadStyle(
            iconRes = R.drawable.ic_swap_horiz,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            tintColor = MaterialTheme.colorScheme.secondary,
            amountColor = MaterialTheme.colorScheme.onSurface
        )
    }

    val titleText = when (val title = transaction.title) {
        is HomeTransactionTitle.Resolved -> {
            val localizedName = resolveCategoryName(transaction.categoryId, title.text)
            if (transaction.isCategoryArchived) {
                stringResource(R.string.transactions_category_archived_suffix, localizedName)
            } else {
                localizedName
            }
        }
        HomeTransactionTitle.IncomeDefault -> stringResource(R.string.home_transaction_type_income)
        HomeTransactionTitle.ExpenseDefault -> stringResource(R.string.home_transaction_type_expense)
        HomeTransactionTitle.TransferDefault -> stringResource(R.string.home_transaction_type_transfer)
        HomeTransactionTitle.TransferFee -> stringResource(R.string.home_transaction_transfer_fee)
        HomeTransactionTitle.UnavailableCategory -> stringResource(R.string.home_transaction_archived_category)
    }

    val unknownAccount = stringResource(R.string.home_transaction_unknown_account)
    val accountText = when (val label = transaction.accountLabel) {
        is HomeTransactionAccountLabel.Single -> label.accountName.ifBlank { unknownAccount }
        is HomeTransactionAccountLabel.Transfer -> {
            val bidi = BidiFormatter.getInstance()
            val source = bidi.unicodeWrap(label.sourceAccountName.ifBlank { unknownAccount })
            val destination = bidi.unicodeWrap(label.destinationAccountName.ifBlank { unknownAccount })
            stringResource(R.string.transactions_transfer_route, source, destination)
        }
    }

    val typeDescription = when (transaction.type) {
        HomeTransactionType.INCOME -> stringResource(R.string.home_transaction_type_income)
        HomeTransactionType.EXPENSE -> stringResource(R.string.home_transaction_type_expense)
        HomeTransactionType.TRANSFER -> stringResource(R.string.home_transaction_type_transfer)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("home_transaction_row_${transaction.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(iconContainerColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = typeDescription,
                tint = iconTintColor,
                modifier = Modifier.size(18.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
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
                text = "$accountText · $dateText",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            transaction.note?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val primaryAmountText = remember(
            transaction.primaryMoney,
            transaction.primaryPrefix,
            transaction.amountDisplay,
            locale
        ) {
            transaction.primaryMoney?.let { money ->
                MoneyFormatter.format(
                    minorUnits = money.minorUnits,
                    currency = money.currency,
                    locale = locale,
                    prefix = transaction.primaryPrefix
                )
            } ?: transaction.amountDisplay
        }
        val secondaryAmountText = remember(
            transaction.secondaryMoney,
            transaction.secondaryAmountDisplay,
            locale
        ) {
            transaction.secondaryMoney?.let { money ->
                MoneyFormatter.format(
                    minorUnits = money.minorUnits,
                    currency = money.currency,
                    locale = locale
                )
            } ?: transaction.secondaryAmountDisplay
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = ltrIsolate(primaryAmountText),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = amountColor,
                maxLines = 1,
                modifier = Modifier.semantics { contentDescription = primaryAmountText }
            )
            secondaryAmountText?.let { received ->
                val secondaryCd = stringResource(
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
                    maxLines = 1,
                    modifier = Modifier.semantics { contentDescription = secondaryCd }
                )
            }
        }
    }
}

@Composable
private fun HomeEmptyCard(
    title: String,
    message: String,
    actionLabel: String,
    actionTestTag: String,
    onAction: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag(actionTestTag)
            ) {
                Text(text = actionLabel)
            }
        }
    }
}

@Composable
private fun HomeLoadingState(modifier: Modifier = Modifier) {
    val loadingDescription = stringResource(R.string.home_loading_cd)
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.semantics { contentDescription = loadingDescription },
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun HomeFullErrorState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.home_error_title),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier.testTag("home_retry_button")
        ) {
            Text(text = stringResource(R.string.home_action_retry))
        }
    }
}

@Composable
private fun HomeErrorBanner(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    bannerTestTag: String,
    retryTestTag: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(bannerTestTag),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            TextButton(
                onClick = onRetry,
                modifier = Modifier.testTag(retryTestTag)
            ) {
                Text(text = stringResource(R.string.home_action_retry))
            }
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.home_action_dismiss))
            }
        }
    }
}

@Composable
private fun HomeInfoBanner(
    message: String,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.home_action_dismiss))
            }
        }
    }
}

@Composable
private fun observationErrorText(error: HomeObservationError): String = when (error) {
    HomeObservationError.ACCOUNTS -> stringResource(R.string.home_error_accounts)
    HomeObservationError.TRANSACTIONS -> stringResource(R.string.home_error_transactions)
    HomeObservationError.ALL -> stringResource(R.string.home_error_title)
}

private fun formatDate(instant: Instant, formatter: DateTimeFormatter): String =
    formatter.format(instant)

private data class QuadStyle(
    val iconRes: Int,
    val containerColor: androidx.compose.ui.graphics.Color,
    val tintColor: androidx.compose.ui.graphics.Color,
    val amountColor: androidx.compose.ui.graphics.Color
)
