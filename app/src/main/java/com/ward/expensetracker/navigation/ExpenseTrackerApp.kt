package com.ward.expensetracker.navigation

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.os.ConfigurationCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ward.expensetracker.R
import com.ward.expensetracker.core.session.GuestAccountNotice
import com.ward.expensetracker.feature.accounts.presentation.ui.AccountsScreen
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsViewModel
import com.ward.expensetracker.feature.auth.presentation.ui.GuestAccountNoticeDialog
import com.ward.expensetracker.feature.auth.presentation.viewmodel.CloudAccountViewModel
import com.ward.expensetracker.feature.home.presentation.ui.HomeScreen
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeViewModel
import com.ward.expensetracker.feature.reports.presentation.ui.ReportsScreen
import com.ward.expensetracker.feature.reports.presentation.viewmodel.ReportsViewModel
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import com.ward.expensetracker.feature.settings.presentation.ui.LanguageSwitchLoadingOverlay
import com.ward.expensetracker.feature.settings.presentation.ui.SettingsScreen
import com.ward.expensetracker.feature.settings.presentation.viewmodel.LanguageSwitchPhase
import com.ward.expensetracker.feature.settings.presentation.viewmodel.LanguageSwitchUiState
import com.ward.expensetracker.feature.settings.presentation.viewmodel.expectedLayoutDirection
import com.ward.expensetracker.feature.transactions.presentation.ui.AddTransactionScreen
import com.ward.expensetracker.feature.transactions.presentation.ui.TransactionsScreen
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionViewModel
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionsViewModel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private data class LocaleDrawAckKey(
    val attemptId: Long,
    val targetLanguage: AppLanguage
)

@Composable
fun ExpenseTrackerApp(
    navController: NavHostController = rememberNavController(),
    languageSwitchState: LanguageSwitchUiState = LanguageSwitchUiState(),
    onLanguageSelected: (AppLanguage) -> Unit = {},
    onLanguageOverlayEntered: (Long) -> Unit = {},
    onTargetLocaleDrawn: (Long, AppLanguage, LayoutDirection) -> Unit = { _, _, _ -> },
    onDismissLanguageSwitchError: () -> Unit = {},
    cloudAccountViewModel: CloudAccountViewModel? = null,
    guestAccountNotice: GuestAccountNotice? = null,
    onDismissGuestAccountNotice: () -> Unit = {}
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isTopLevelDestination = currentDestination?.route in TopLevelDestination.entries.map { it.route }

    val navigateToTopLevel: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(AppRoutes.HOME) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openAddTransaction: () -> Unit = {
        navController.navigate(AppRoutes.ADD_TRANSACTION) {
            launchSingleTop = true
        }
    }

    val openSettings: () -> Unit = {
        navController.navigate(AppRoutes.SETTINGS) {
            launchSingleTop = true
        }
    }

    val openCategories: () -> Unit = {
        navController.navigate(AppRoutes.CATEGORIES) {
            launchSingleTop = true
        }
    }

    LocaleSwitchOverlayHost(
        languageSwitchState = languageSwitchState,
        onLanguageOverlayEntered = onLanguageOverlayEntered,
        onTargetLocaleDrawn = onTargetLocaleDrawn
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (isTopLevelDestination) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        TopLevelDestination.entries.forEach { destination ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == destination.route
                            } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(destination.route) },
                                icon = {
                                    Icon(
                                        painter = painterResource(id = destination.iconRes),
                                        contentDescription = stringResource(id = destination.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(id = destination.labelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(destination.testTag)
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (isTopLevelDestination) {
                    FloatingActionButton(
                        onClick = openAddTransaction,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("add_transaction_fab")
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_add),
                            contentDescription = stringResource(id = R.string.cd_add_transaction)
                        )
                    }
                }
            }
        ) { innerPadding ->
            val tabContentModifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .consumeWindowInsets(WindowInsets.navigationBars)

            NavHost(
                navController = navController,
                startDestination = AppRoutes.HOME,
                modifier = Modifier.fillMaxSize()
            ) {
                composable(route = AppRoutes.HOME) {
                    val homeViewModel: HomeViewModel = hiltViewModel()
                    HomeScreen(
                        viewModel = homeViewModel,
                        onAddTransaction = openAddTransaction,
                        onOpenAccounts = { navigateToTopLevel(AppRoutes.ACCOUNTS) },
                        onOpenTransactions = { navigateToTopLevel(AppRoutes.TRANSACTIONS) },
                        onOpenSettings = openSettings,
                        modifier = tabContentModifier
                    )
                }

                composable(route = AppRoutes.TRANSACTIONS) {
                    val transactionsViewModel: TransactionsViewModel = hiltViewModel()
                    TransactionsScreen(
                        viewModel = transactionsViewModel,
                        modifier = tabContentModifier
                    )
                }

                composable(route = AppRoutes.ACCOUNTS) {
                    val accountsViewModel: AccountsViewModel = hiltViewModel()
                    Box(modifier = tabContentModifier) {
                        AccountsScreen(
                            viewModel = accountsViewModel,
                            onBack = { navController.popBackStack() },
                            onAccountSelected = { accountId ->
                                navController.navigate("${AppRoutes.ACCOUNT_LEDGER}/$accountId") {
                                    launchSingleTop = true
                                }
                            },
                            onAccountActions = {},
                            showBackButton = false
                        )
                    }
                }

                composable(route = AppRoutes.REPORTS) {
                    val reportsViewModel: ReportsViewModel = hiltViewModel()
                    ReportsScreen(
                        viewModel = reportsViewModel,
                        onAddTransaction = openAddTransaction,
                        modifier = tabContentModifier
                    )
                }

                composable(
                    route = "${AppRoutes.ACCOUNT_LEDGER}/{accountId}",
                    arguments = listOf(androidx.navigation.navArgument("accountId") { type = androidx.navigation.NavType.StringType })
                ) {
                    val ledgerViewModel: com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountLedgerViewModel = hiltViewModel()
                    com.ward.expensetracker.feature.accounts.presentation.ui.AccountLedgerScreen(
                        viewModel = ledgerViewModel,
                        onBack = { navController.popBackStack() },
                        modifier = tabContentModifier
                    )
                }

                composable(route = AppRoutes.ADD_TRANSACTION) {
                    val addTransactionViewModel: AddTransactionViewModel = hiltViewModel()
                    val exitAddTransaction = {
                        if (navController.currentDestination?.route == AppRoutes.ADD_TRANSACTION) {
                            navController.popBackStack()
                        }
                    }
                    AddTransactionScreen(
                        viewModel = addTransactionViewModel,
                        onBack = exitAddTransaction,
                        onSuccess = exitAddTransaction,
                        onAddAccount = { navigateToTopLevel(AppRoutes.ACCOUNTS) }
                    )
                }

                composable(route = AppRoutes.SETTINGS) {
                    val exitSettings: () -> Unit = {
                        if (navController.currentDestination?.route == AppRoutes.SETTINGS) {
                            val popped = navController.popBackStack()
                            if (!popped) {
                                navController.navigate(AppRoutes.HOME) {
                                    popUpTo(AppRoutes.SETTINGS) {
                                        inclusive = true
                                    }
                                    launchSingleTop = true
                                }
                            }
                        }
                    }
                    SettingsScreen(
                        onBackClick = exitSettings,
                        onManageCategoriesClick = openCategories,
                        languageSwitchState = languageSwitchState,
                        onLanguageSelected = onLanguageSelected,
                        onDismissLanguageSwitchError = onDismissLanguageSwitchError,
                        cloudAccountViewModel = cloudAccountViewModel ?: hiltViewModel(),
                        modifier = Modifier.fillMaxSize()
                    )
                }

                composable(route = AppRoutes.CATEGORIES) {
                    val categoriesViewModel: com.ward.expensetracker.feature.categories.presentation.viewmodel.CategoriesViewModel = hiltViewModel()
                    com.ward.expensetracker.feature.categories.presentation.ui.CategoriesScreen(
                        viewModel = categoriesViewModel,
                        onBack = { navController.popBackStack() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        if (guestAccountNotice != null) {
            GuestAccountNoticeDialog(
                notice = guestAccountNotice,
                onDismiss = onDismissGuestAccountNotice
            )
        }
    }
}

/**
 * Single root-level host that renders [LanguageSwitchLoadingOverlay] over [content] and
 * acknowledges target-locale UI readiness strictly after [content] completes its draw pass
 * (`drawWithContent`) under the updated `Configuration` and `LayoutDirection`.
 */
@Composable
internal fun LocaleSwitchOverlayHost(
    languageSwitchState: LanguageSwitchUiState,
    onLanguageOverlayEntered: (Long) -> Unit,
    onTargetLocaleDrawn: (Long, AppLanguage, LayoutDirection) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val configuration = LocalConfiguration.current
    val layoutDirection = LocalLayoutDirection.current
    val hostView = LocalView.current
    val activeLocaleTag = ConfigurationCompat.getLocales(configuration).get(0)?.toLanguageTag()

    val awaitingTarget = languageSwitchState.targetLanguage?.takeIf {
        languageSwitchState.phase == LanguageSwitchPhase.AWAITING_TARGET_DRAW &&
            languageSwitchState.hasDispatchedLocale
    }
    val activeAckKey = if (
        awaitingTarget != null &&
        !activeLocaleTag.isNullOrBlank() &&
        AppLanguage.fromLanguageTag(activeLocaleTag) == awaitingTarget &&
        layoutDirection == awaitingTarget.expectedLayoutDirection()
    ) {
        LocaleDrawAckKey(
            attemptId = languageSwitchState.attemptId,
            targetLanguage = awaitingTarget
        )
    } else {
        null
    }

    val activeAckKeyState = rememberUpdatedState(activeAckKey)
    val drawCompletedForKey = remember(activeAckKey) { mutableStateOf(false) }
    val recordedDrawRef = remember(activeAckKey) { BooleanArray(1) }
    val currentOnTargetLocaleDrawn by rememberUpdatedState(onTargetLocaleDrawn)

    LaunchedEffect(activeAckKey, drawCompletedForKey.value, hostView) {
        val ackKey = activeAckKey ?: return@LaunchedEffect
        if (!drawCompletedForKey.value) return@LaunchedEffect
        awaitViewPostDrawCommit(hostView)
        currentOnTargetLocaleDrawn(ackKey.attemptId, ackKey.targetLanguage, layoutDirection)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    val keyForFrame = activeAckKeyState.value
                    drawContent()
                    if (keyForFrame != null && !recordedDrawRef[0]) {
                        recordedDrawRef[0] = true
                        drawCompletedForKey.value = true
                    }
                }
        ) {
            content()
        }

        LanguageSwitchLoadingOverlay(
            visible = languageSwitchState.isSwitching,
            onOverlayEntered = { onLanguageOverlayEntered(languageSwitchState.attemptId) }
        )
    }
}

private suspend fun awaitViewPostDrawCommit(hostView: View) {
    suspendCancellableCoroutine<Unit> { continuation ->
        val runnable = Runnable {
            if (continuation.isActive) {
                continuation.resume(Unit)
            }
        }
        continuation.invokeOnCancellation {
            hostView.removeCallbacks(runnable)
        }
        if (!hostView.post(runnable) && continuation.isActive) {
            continuation.resume(Unit)
        }
    }
}
