package com.ward.expensetracker.navigation

import android.os.Bundle
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.ActiveDataSpace
import com.ward.expensetracker.core.dataspace.LocalDataSpaceId
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataSpaceScopedNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var dummyDatabase: ExpenseTrackerDatabase

    @Before
    fun setUp() {
        dummyDatabase = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        ).setDriver(AndroidSQLiteDriver()).build()
    }

    @After
    fun tearDown() {
        dummyDatabase.close()
    }

    @Test
    fun switchingDataSpaceRecreatesViewModelsClearsOldStoreAndResetsNavBackStack() {
        var activeSpace by mutableStateOf<ActiveDataSpace?>(testSpace(LocalDataSpaceId.Guest, 1L))
        var hostMounted by mutableStateOf(true)
        val retainer = DataSpaceScopeRetainer()
        val createdInstances = mutableListOf<String>()
        val clearedInstances = mutableListOf<String>()

        composeRule.setContent {
            ExpenseTrackerTheme {
                val space = activeSpace
                if (hostMounted && space != null) {
                    DataSpaceScopedHost(space = space, retainer = retainer) {
                        ScopedNavTestHarness(
                            onVmCreated = { createdInstances += it },
                            onVmCleared = { clearedInstances += it }
                        )
                    }
                }
            }
        }

        // Navigate Guest into AccountLedger route and mutate SavedStateHandle + rememberSaveable
        composeRule.onNodeWithTag("current_route").assertTextEquals(AppRoutes.HOME)
        composeRule.onNodeWithTag("bump_vm_state").performClick()
        composeRule.onNodeWithTag("vm_saved_counter").assertTextEquals("1")
        composeRule.onNodeWithTag("go_ledger").performClick()
        composeRule.onNodeWithTag("current_route").assertTextEquals("${AppRoutes.ACCOUNT_LEDGER}/acc-1")
        val guestInstanceId = createdInstances.last()

        // Switch Guest (gen 1) -> Account A (gen 2)
        composeRule.runOnUiThread {
            activeSpace = testSpace(LocalDataSpaceId.Account("uid-a"), 2L)
        }
        composeRule.waitForIdle()

        // Guest VM must have received onCleared(), new VM instantiated, back stack reset to HOME,
        // and SavedStateHandle counter back at 0!
        assertTrue(clearedInstances.contains(guestInstanceId))
        val accountAInstanceId = createdInstances.last()
        assertNotEquals(guestInstanceId, accountAInstanceId)
        composeRule.onNodeWithTag("current_route").assertTextEquals(AppRoutes.HOME)
        composeRule.onNodeWithTag("vm_saved_counter").assertTextEquals("0")

        // Mutate Account A state & navigate deep
        composeRule.onNodeWithTag("bump_vm_state").performClick()
        composeRule.onNodeWithTag("go_ledger").performClick()
        composeRule.onNodeWithTag("current_route").assertTextEquals("${AppRoutes.ACCOUNT_LEDGER}/acc-1")
        composeRule.onNodeWithTag("vm_saved_counter").assertTextEquals("1")

        // Switch Account A (gen 2) -> Account B (gen 3)
        composeRule.runOnUiThread {
            activeSpace = testSpace(LocalDataSpaceId.Account("uid-b"), 3L)
        }
        composeRule.waitForIdle()

        assertTrue(clearedInstances.contains(accountAInstanceId))
        val accountBInstanceId = createdInstances.last()
        assertNotEquals(accountAInstanceId, accountBInstanceId)
        composeRule.onNodeWithTag("current_route").assertTextEquals(AppRoutes.HOME)
        composeRule.onNodeWithTag("vm_saved_counter").assertTextEquals("0")

        // Leaving Ready (clearActiveScope) clears B immediately
        composeRule.runOnUiThread {
            activeSpace = null
            retainer.clearActiveScope()
        }
        composeRule.waitForIdle()
        assertTrue(clearedInstances.contains(accountBInstanceId))
        assertNull(retainer.currentScopeKeyOrNull())
    }

    @Test
    fun sameSpaceConfigChangeRetainsViewModelAndProcessDeathIsolatedByPersistenceKey() {
        val originalRetainer = DataSpaceScopeRetainer()
        var activeSpace by mutableStateOf(testSpace(LocalDataSpaceId.Account("uid-a"), 1L))
        var hostVisible by mutableStateOf(true)
        val createdInstances = mutableListOf<String>()
        val clearedInstances = mutableListOf<String>()

        composeRule.setContent {
            ExpenseTrackerTheme {
                if (hostVisible) {
                    DataSpaceScopedHost(space = activeSpace, retainer = originalRetainer) {
                        ScopedNavTestHarness(
                            onVmCreated = { createdInstances += it },
                            onVmCleared = { clearedInstances += it }
                        )
                    }
                }
            }
        }

        // Navigate Account A to ledger & mutate state
        composeRule.onNodeWithTag("bump_vm_state").performClick()
        composeRule.onNodeWithTag("go_ledger").performClick()
        composeRule.onNodeWithTag("current_route").assertTextEquals("${AppRoutes.ACCOUNT_LEDGER}/acc-1")
        val initialInstanceId = createdInstances.single()

        // 1. Config-change simulation: dispose host while retainer survives cleanly -> save bundle
        val savedBundle: Bundle? = composeRule.runOnUiThread {
            val saved = originalRetainer.saveToBundle()
            hostVisible = false
            saved
        }
        composeRule.waitForIdle()

        // Re-seed & remount host with SAME (uid-a, gen 1) -> retains EXACT SAME ViewModel instance!
        composeRule.runOnUiThread {
            originalRetainer.seedRestoredState(savedBundle)
            hostVisible = true
        }
        composeRule.waitForIdle()

        assertEquals(initialInstanceId, createdInstances.last())
        assertTrue(clearedInstances.isEmpty())
        composeRule.onNodeWithTag("current_route").assertTextEquals("${AppRoutes.ACCOUNT_LEDGER}/acc-1")
        composeRule.onNodeWithTag("vm_saved_counter").assertTextEquals("1")

        // 2. Process-death simulation: fresh retainer seeded with Account A's bundle, but started as Account B!
        val crossUserRetainer = DataSpaceScopeRetainer().apply {
            seedRestoredState(savedBundle)
        }
        val restoredForB = crossUserRetainer.consumeMatchingSavedState(
            DataSpaceScopeKey(LocalDataSpaceId.Account("uid-b"), 1L)
        )
        assertNull("Account A's saved bundle MUST NOT restore into Account B", restoredForB)

        // Fresh retainer seeded with Account A's bundle, started as Guest -> rejected!
        val guestRetainer = DataSpaceScopeRetainer().apply {
            seedRestoredState(savedBundle)
        }
        assertNull(
            "Account A's saved bundle MUST NOT restore into Guest",
            guestRetainer.consumeMatchingSavedState(DataSpaceScopeKey(LocalDataSpaceId.Guest, 1L))
        )

        // Fresh retainer seeded with Account A's bundle, started as Account A -> accepted cleanly!
        val sameUserRetainer = DataSpaceScopeRetainer().apply {
            seedRestoredState(savedBundle)
        }
        val restoredForA = sameUserRetainer.consumeMatchingSavedState(
            DataSpaceScopeKey(LocalDataSpaceId.Account("uid-a"), 99L)
        )
        assertTrue("Expected matching Account A bundle to be restored", restoredForA != null)
    }

    private fun testSpace(id: LocalDataSpaceId, generation: Long): ActiveDataSpace {
        return TestDataSpaceFactory.spaceForUiTest(
            database = dummyDatabase,
            spaceId = id,
            generation = generation
        )
    }
}

class ScopedProbeViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    val instanceId: String = UUID.randomUUID().toString()
    var onClearedCallback: (() -> Unit)? = null

    fun counter(): Int = savedStateHandle[KEY_COUNTER] ?: 0

    fun increment() {
        savedStateHandle[KEY_COUNTER] = counter() + 1
    }

    override fun onCleared() {
        onClearedCallback?.invoke()
        super.onCleared()
    }

    private companion object {
        const val KEY_COUNTER = "probe_counter"
    }
}

@Composable
private fun ScopedNavTestHarness(
    onVmCreated: (String) -> Unit,
    onVmCleared: (String) -> Unit,
    navController: NavHostController = rememberNavController()
) {
    val probeVm: ScopedProbeViewModel = viewModel()
    var rememberedOnce by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(probeVm.instanceId) {
        onVmCreated(probeVm.instanceId)
        probeVm.onClearedCallback = { onVmCleared(probeVm.instanceId) }
    }
    var uiCounter by androidx.compose.runtime.remember(probeVm) {
        mutableStateOf(probeVm.counter())
    }
    val backStack by navController.currentBackStackEntryAsState()
    val routePattern = backStack?.destination?.route ?: AppRoutes.HOME
    val accountArg = backStack?.arguments?.getString("accountId")
    val resolvedRoute = if (accountArg != null) "${AppRoutes.ACCOUNT_LEDGER}/$accountArg" else routePattern

    Column {
        Text(
            text = resolvedRoute,
            modifier = Modifier.testTag("current_route")
        )
        Text(
            text = uiCounter.toString(),
            modifier = Modifier.testTag("vm_saved_counter")
        )
        Button(
            onClick = {
                probeVm.increment()
                uiCounter = probeVm.counter()
                rememberedOnce = true
            },
            modifier = Modifier.testTag("bump_vm_state")
        ) {
            Text("Bump")
        }
        Button(
            onClick = {
                navController.navigate("${AppRoutes.ACCOUNT_LEDGER}/acc-1")
            },
            modifier = Modifier.testTag("go_ledger")
        ) {
            Text("Go Ledger")
        }

        NavHost(navController = navController, startDestination = AppRoutes.HOME) {
            composable(AppRoutes.HOME) {
                Text("Home Route", modifier = Modifier.testTag("route_home_body"))
            }
            composable("${AppRoutes.ACCOUNT_LEDGER}/{accountId}") {
                Text("Ledger Route", modifier = Modifier.testTag("route_ledger_body"))
            }
        }
    }
}
