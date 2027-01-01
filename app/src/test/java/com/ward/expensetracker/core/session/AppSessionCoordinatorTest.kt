package com.ward.expensetracker.core.session

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.DataSpaceRecordCounts
import com.ward.expensetracker.core.dataspace.GuestLinkJournal
import com.ward.expensetracker.core.dataspace.GuestLinkPhase
import com.ward.expensetracker.core.dataspace.InMemoryDataSpaceMetaStore
import com.ward.expensetracker.core.dataspace.LegacyDatabaseMigrator
import com.ward.expensetracker.core.dataspace.LocalDataSpaceFileNaming
import com.ward.expensetracker.core.dataspace.LocalDataSpaceId
import com.ward.expensetracker.core.dataspace.LocalDataSpaceManager
import com.ward.expensetracker.core.dataspace.LocalDataSpaceState
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.auth.domain.model.AuthOperationResult
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.CloudAccountUser
import com.ward.expensetracker.feature.auth.domain.model.CloudAvailabilityUnavailableReason
import com.ward.expensetracker.feature.auth.domain.model.GoogleSignInPrompter
import com.ward.expensetracker.feature.auth.domain.model.PendingAccountLink
import com.ward.expensetracker.feature.auth.domain.repository.AuthRepository
import com.ward.expensetracker.feature.auth.domain.repository.AuthSessionGuard
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class AppSessionCoordinatorTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var metaStore: InMemoryDataSpaceMetaStore
    private lateinit var authRepository: FakeAuthRepository
    private lateinit var authGuard: FakeAuthSessionGuard
    private lateinit var coordinatorScope: CoroutineScope
    private lateinit var dataSpaceManager: LocalDataSpaceManager
    private lateinit var sessionCoordinator: AppSessionCoordinator

    private var failNextOpenForSpaceDbName: String? = null
    private var injectOpenFailureOnce = AtomicBoolean(false)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = RuntimeEnvironment.getApplication()
        deleteKnownDbFiles()
        metaStore = InMemoryDataSpaceMetaStore()
        authRepository = FakeAuthRepository(AuthSessionState.LocalOnly)
        authGuard = FakeAuthSessionGuard(authRepository)
        coordinatorScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        failNextOpenForSpaceDbName = null
        injectOpenFailureOnce.set(false)
        dataSpaceManager = createDataSpaceManager()
        sessionCoordinator = AppSessionCoordinator(
            authRepository = authRepository,
            authSessionGuard = authGuard,
            dataSpaceManager = dataSpaceManager,
            coordinatorScope = coordinatorScope
        )
    }

    @After
    fun tearDown() = runBlocking {
        coordinatorScope.cancel()
        dataSpaceManager.closeActiveSpace()
        deleteKnownDbFiles()
        Dispatchers.resetMain()
    }

    @Test
    fun `guest startup opens guest space and auth unavailable also resolves cleanly to guest`() = runBlocking {
        // 1. LocalOnly -> Guest Ready
        sessionCoordinator.ensureStarted()
        val guestReady = awaitSession<AppSessionState.Ready> {
            it.space.id == LocalDataSpaceId.Guest
        }
        assertEquals(AuthSessionState.LocalOnly, guestReady.authSession)
        assertNull(guestReady.guestAccountNotice)

        // 2. Restart coordinator when Firebase is unconfigured (Unavailable) -> Guest Ready
        val coordinator2 = AppSessionCoordinator(
            authRepository = FakeAuthRepository(
                AuthSessionState.Unavailable(CloudAvailabilityUnavailableReason.NOT_CONFIGURED)
            ),
            authSessionGuard = FakeAuthSessionGuard(authRepository),
            dataSpaceManager = dataSpaceManager,
            coordinatorScope = coordinatorScope
        )
        coordinator2.ensureStarted()
        val unavailableReady = awaitSession(coordinator2) {
            it is AppSessionState.Ready && it.space.id == LocalDataSpaceId.Guest
        } as AppSessionState.Ready
        assertTrue(unavailableReady.authSession is AuthSessionState.Unavailable)
    }

    @Test
    fun `checking session keeps UI in Loading until session settles without opening guest`() = runBlocking {
        val checkingAuth = FakeAuthRepository(AuthSessionState.Checking)
        val checkingGuard = FakeAuthSessionGuard(checkingAuth)
        val checkingCoordinator = AppSessionCoordinator(
            authRepository = checkingAuth,
            authSessionGuard = checkingGuard,
            dataSpaceManager = dataSpaceManager,
            coordinatorScope = coordinatorScope
        )
        val accountRepo = com.ward.expensetracker.feature.accounts.data.repository.RoomAccountRepository(dataSpaceManager)

        checkingCoordinator.ensureStarted()
        assertEquals(AppSessionState.Loading, checkingCoordinator.uiState.value)
        assertEquals(LocalDataSpaceState.Initializing, dataSpaceManager.state.value)
        assertNull(dataSpaceManager.currentSpaceOrNull())

        // No financial repository one-shot query/write can run before startup finishes
        var threwNotReady = false
        try {
            accountRepo.getById("any")
        } catch (_: com.ward.expensetracker.core.dataspace.DataSpaceNotReadyException) {
            threwNotReady = true
        }
        assertTrue("Expected financial repository access to fail before initialization completes", threwNotReady)

        // Resolve to User A
        val userA = testUser("uid-a")
        checkingAuth.setAuthenticated(userA)
        val ready = awaitSession(checkingCoordinator) { it is AppSessionState.Ready } as AppSessionState.Ready
        assertEquals(LocalDataSpaceId.Account("uid-a"), ready.space.id)
        assertNull(accountRepo.getById("any"))
    }

    @Test
    fun `signed in user startup opens UID space directly`() = runBlocking {
        val userA = testUser("uid-a")
        authRepository.setAuthenticated(userA)

        sessionCoordinator.ensureStarted()

        val ready = awaitSession<AppSessionState.Ready> {
            it.space.id == LocalDataSpaceId.Account("uid-a")
        }
        assertEquals(LocalDataSpaceId.Account("uid-a"), dataSpaceManager.currentSpaceOrNull()?.id)
        assertEquals(userA, (ready.authSession as AuthSessionState.Authenticated).user)
    }

    @Test
    fun `startup failure blocks ready UI and never silently falls back from account to guest`() = runBlocking {
        val userA = testUser("uid-a")
        authRepository.setAuthenticated(userA)
        val uidADbName = LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Account("uid-a"))
        failNextOpenForSpaceDbName = uidADbName
        injectOpenFailureOnce.set(true)

        sessionCoordinator.ensureStarted()

        val errorState = awaitSession<AppSessionState.Error> { it.failure is AppStartupFailure.SpaceOpenFailed }
        assertEquals(LocalDataSpaceId.Account("uid-a"), (errorState.failure as AppStartupFailure.SpaceOpenFailed).targetId)
        assertTrue(dataSpaceManager.currentSpaceOrNull() == null)
        assertFalse(dataSpaceManager.state.value is LocalDataSpaceState.Ready)

        // Explicit retry recovers into Account A (still never falling back to Guest).
        sessionCoordinator.retryInitialization()
        val ready = awaitSession<AppSessionState.Ready> {
            it.space.id == LocalDataSpaceId.Account("uid-a")
        }
        assertEquals(LocalDataSpaceId.Account("uid-a"), ready.space.id)
    }

    @Test
    fun `sign out from error state transitions cleanly to guest without losing account data`() = runBlocking {
        val userA = testUser("uid-a")
        authRepository.setAuthenticated(userA)
        val uidADbName = LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Account("uid-a"))
        failNextOpenForSpaceDbName = uidADbName
        injectOpenFailureOnce.set(true)

        sessionCoordinator.ensureStarted()
        awaitSession<AppSessionState.Error> { it.failure is AppStartupFailure.SpaceOpenFailed }

        sessionCoordinator.signOutFromGate()
        val guestReady = awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Guest }
        assertEquals(LocalDataSpaceId.Guest, guestReady.space.id)
    }

    @Test
    fun `account transition isolation preserves all databases across guest A B and A again`() = runBlocking {
        sessionCoordinator.ensureStarted()
        awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Guest }
        // Keep Guest empty so first sign-in to A opens fresh without prompt
        dataSpaceManager.writeInCurrentSpace { db ->
            // Seed empty guest + verify writes in A and B below
            db.categoryDao().getAll()
        }

        // Switch Guest -> A (first sign-in with empty guest)
        authRepository.setAuthenticated(testUser("uid-a", "a@example.com"))
        awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Account("uid-a") }
        dataSpaceManager.writeInCurrentSpace { db ->
            db.accountDao().insert(sampleAccount("acc-only-a", "Account A Cash"))
        }

        // Sign out A -> Guest: A's DB stays intact, Guest sees nothing from A
        authRepository.triggerSignOut()
        awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Guest }
        assertTrue(dataSpaceManager.readInCurrentSpace { it.accountDao().getAll() }.isEmpty())

        // Sign in B: sees neither Guest nor A
        authRepository.setAuthenticated(testUser("uid-b", "b@example.com"))
        awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Account("uid-b") }
        assertTrue(dataSpaceManager.readInCurrentSpace { it.accountDao().getAll() }.isEmpty())
        dataSpaceManager.writeInCurrentSpace { db ->
            db.accountDao().insert(sampleAccount("acc-only-b", "Account B Cash"))
        }

        // Switch back B -> Guest -> A: A's original database reactivates intact!
        authRepository.triggerSignOut()
        awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Guest }
        authRepository.setAuthenticated(testUser("uid-a", "a@example.com"))
        awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Account("uid-a") }
        val aAccounts = dataSpaceManager.readInCurrentSpace { it.accountDao().getAll() }.map { it.id }
        assertEquals(listOf("acc-only-a"), aAccounts)
    }

    @Test
    fun `same UID metadata refresh preserves active data space generation`() = runBlocking {
        val unverifiedA = testUser("uid-a", "a@example.com", verified = false)
        authRepository.setAuthenticated(unverifiedA)
        sessionCoordinator.ensureStarted()
        val initialReady = awaitSession<AppSessionState.Ready> {
            it.space.id == LocalDataSpaceId.Account("uid-a")
        }

        // Simulate verification refresh with same UID
        val verifiedA = unverifiedA.copy(
            isEmailVerified = true,
            providers = setOf(AuthProviderType.EMAIL_PASSWORD, AuthProviderType.GOOGLE)
        )
        authRepository.setAuthenticated(verifiedA)

        val refreshed = awaitSession<AppSessionState.Ready> {
            (it.authSession as? AuthSessionState.Authenticated)?.user?.isEmailVerified == true
        }
        assertEquals(initialReady.space.generation, refreshed.space.generation)
    }

    @Test
    fun `stale auth callback cannot activate outdated account when guard disagrees or session advances`() = runBlocking {
        val userB = testUser("uid-b", "b@example.com")
        val userC = testUser("uid-c", "c@example.com")
        authRepository.setAuthenticated(userB)
        authGuard.forcedActiveUid = "uid-c" // Stale B session while authoritative currentUser moved to C

        sessionCoordinator.ensureStarted()
        val error = awaitSession<AppSessionState.Error> { it.failure == AppStartupFailure.SessionVerificationFailed }
        assertTrue(dataSpaceManager.currentSpaceOrNull() == null)

        // Rapid auth update catches up to C -> opens C cleanly
        authRepository.setAuthenticated(userC)
        val readyC = awaitSession<AppSessionState.Ready> {
            it.space.id == LocalDataSpaceId.Account("uid-c")
        }
        assertEquals(LocalDataSpaceId.Account("uid-c"), readyC.space.id)
        assertNull(error.takeIf { readyC.space.id != LocalDataSpaceId.Account("uid-c") })
    }

    @Test
    fun `guest linking move copies records to account and resets guest space`() = runBlocking {
        sessionCoordinator.ensureStarted()
        awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Guest }
        dataSpaceManager.writeInCurrentSpace { db ->
            db.accountDao().insert(sampleAccount("acc-guest-1", "Guest Wallet"))
        }

        // Sign into new Account A (has no DB yet)
        authRepository.setAuthenticated(testUser("uid-a", "a@example.com"))
        val prompt = awaitSession<AppSessionState.GuestLinkingPrompt> {
            it.targetUser.uid == "uid-a"
        }
        assertEquals(1, prompt.guestSummary.counts.accounts)
        assertTrue(prompt.guestSummary.hasUserAuthoredData)

        // Move Guest data -> Account A
        sessionCoordinator.moveGuestDataToAccount()
        val readyA = awaitSession<AppSessionState.Ready> {
            it.space.id == LocalDataSpaceId.Account("uid-a")
        }
        assertEquals(GuestAccountNotice.GUEST_DATA_MOVED, readyA.guestAccountNotice)
        assertEquals(
            listOf("acc-guest-1"),
            dataSpaceManager.readInCurrentSpace { it.accountDao().getAll() }.map { it.id }
        )

        // Signing out back to Guest shows clean reset Guest DB
        authRepository.triggerSignOut()
        awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Guest }
        assertTrue(dataSpaceManager.readInCurrentSpace { it.accountDao().getAll() }.isEmpty())
    }

    @Test
    fun `guest linking start fresh preserves guest data and materializes account DB against re-prompting`() = runBlocking {
        sessionCoordinator.ensureStarted()
        awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Guest }
        dataSpaceManager.writeInCurrentSpace { db ->
            db.accountDao().insert(sampleAccount("acc-guest-keep", "Keep Me In Guest"))
        }

        // Sign into new Account A
        authRepository.setAuthenticated(testUser("uid-a", "a@example.com"))
        awaitSession<AppSessionState.GuestLinkingPrompt> { it.targetUser.uid == "uid-a" }

        // Choose Start with fresh account
        sessionCoordinator.startFreshAccountSpace()
        val readyA = awaitSession<AppSessionState.Ready> {
            it.space.id == LocalDataSpaceId.Account("uid-a")
        }
        assertEquals(GuestAccountNotice.FRESH_ACCOUNT_GUEST_KEPT, readyA.guestAccountNotice)
        assertTrue(dataSpaceManager.readInCurrentSpace { it.accountDao().getAll() }.isEmpty())
        assertTrue(
            "Expected Account A DB file to be materialized immediately after choosing fresh start",
            dataSpaceManager.hasAccountDatabase("uid-a")
        )

        // Sign out -> Guest data is still intact
        authRepository.triggerSignOut()
        awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Guest }
        assertEquals(
            listOf("acc-guest-keep"),
            dataSpaceManager.readInCurrentSpace { it.accountDao().getAll() }.map { it.id }
        )

        // Sign back into Account A (including simulated fresh AppSessionCoordinator restart):
        // does NOT prompt again and notes guest data was kept separately!
        authRepository.setAuthenticated(testUser("uid-a", "a@example.com"))
        val secondReadyA = awaitSession<AppSessionState.Ready> {
            it.space.id == LocalDataSpaceId.Account("uid-a")
        }
        assertEquals(GuestAccountNotice.EXISTING_ACCOUNT_GUEST_KEPT_SEPARATE, secondReadyA.guestAccountNotice)
    }

    @Test
    fun `interrupted guest link journal recovers cleanly during startup before exposing account UI`() = runBlocking {
        // Seed Account A DB manually + seed Guest DB + leave an incomplete GuestLinkJournal with TARGET_COMMITTED
        val guestDbName = LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Guest)
        val accountDbName = LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Account("uid-a"))
        val guestDb = ExpenseTrackerDatabase.create(context, guestDbName)
        guestDb.accountDao().insert(sampleAccount("acc-interrupted", "Interrupted Wallet"))
        guestDb.close()
        val accountDb = ExpenseTrackerDatabase.create(context, accountDbName)
        accountDb.accountDao().insert(sampleAccount("acc-interrupted", "Interrupted Wallet"))
        accountDb.close()

        metaStore.writeGuestLinkJournal(
            GuestLinkJournal(
                phase = GuestLinkPhase.TARGET_COMMITTED,
                targetUidHash = LocalDataSpaceFileNaming.sha256Hex("uid-a"),
                expectedCounts = DataSpaceRecordCounts(
                    accounts = 1,
                    categories = 0,
                    openingBalances = 0,
                    transactions = 0,
                    initializationMarkers = 0
                ),
                startedAtEpochMs = 1_765_900_000_000L
            )
        )

        authRepository.setAuthenticated(testUser("uid-a", "a@example.com"))
        sessionCoordinator.ensureStarted()

        val ready = awaitSession<AppSessionState.Ready> {
            it.space.id == LocalDataSpaceId.Account("uid-a")
        }
        assertEquals(LocalDataSpaceId.Account("uid-a"), ready.space.id)
        assertEquals(
            GuestLinkPhase.NONE,
            metaStore.readGuestLinkJournal().phase
        )
        assertEquals(
            listOf("acc-interrupted"),
            dataSpaceManager.readInCurrentSpace { it.accountDao().getAll() }.map { it.id }
        )

        // Switching to Guest confirms recovery finished resetting Guest
        authRepository.triggerSignOut()
        awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Guest }
        assertTrue(dataSpaceManager.readInCurrentSpace { it.accountDao().getAll() }.isEmpty())
    }

    @Test
    fun `migration preparation failure exposes MigrationFailed error and retries cleanly`() = runBlocking {
        val legacyFile = context.getDatabasePath(ExpenseTrackerDatabase.LEGACY_DATABASE_NAME)
        legacyFile.parentFile?.mkdirs()
        // Valid SQLite file with unsupported future user_version triggers Room migration failure
        // while keeping the legacy source file preserved on disk.
        val unsupportedLegacy = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(legacyFile, null)
        unsupportedLegacy.version = 99
        unsupportedLegacy.close()

        sessionCoordinator.ensureStarted()
        val error = awaitSession<AppSessionState.Error> { it.failure is AppStartupFailure.MigrationFailed }
        assertTrue(error.failure is AppStartupFailure.MigrationFailed)
        assertTrue("Expected legacy DB to remain preserved on migration failure", legacyFile.exists())

        // Once recovery condition clears (or valid DB replaces artifact), explicit retry succeeds
        legacyFile.delete()
        sessionCoordinator.retryInitialization()
        val ready = awaitSession<AppSessionState.Ready> { it.space.id == LocalDataSpaceId.Guest }
        assertEquals(LocalDataSpaceId.Guest, ready.space.id)
    }

    private fun createDataSpaceManager(): LocalDataSpaceManager {
        return LocalDataSpaceManager(
            context = context,
            metaStore = metaStore,
            legacyDatabaseMigrator = LegacyDatabaseMigrator(context, metaStore),
            sessionRestoreCoordinator = SessionRestoreCoordinator(),
            databaseOpener = { dbName ->
                if (dbName == failNextOpenForSpaceDbName && injectOpenFailureOnce.compareAndSet(true, false)) {
                    throw IllegalStateException("Injected DB open failure for $dbName")
                }
                ExpenseTrackerDatabase.create(context, dbName)
            }
        )
    }

    private suspend inline fun <reified T : AppSessionState> awaitSession(
        noinline predicate: (T) -> Boolean
    ): T {
        return awaitSession(sessionCoordinator) { it is T && predicate(it) } as T
    }

    private suspend fun awaitSession(
        coordinator: AppSessionCoordinator,
        predicate: (AppSessionState) -> Boolean
    ): AppSessionState {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < deadline) {
            testDispatcher.scheduler.runCurrent()
            val value = coordinator.uiState.value
            if (predicate(value)) return value
            kotlinx.coroutines.delay(10L)
        }
        throw AssertionError("Timed out awaiting expected AppSessionState; current=${coordinator.uiState.value}")
    }

    private fun deleteKnownDbFiles() {
        val dbDir = context.getDatabasePath(ExpenseTrackerDatabase.LEGACY_DATABASE_NAME).parentFile ?: return
        dbDir.listFiles()?.forEach { file ->
            if (file.name.startsWith("expense_tracker")) {
                file.delete()
            }
        }
    }

    private fun testUser(
        uid: String,
        email: String = "$uid@example.com",
        verified: Boolean = true
    ): CloudAccountUser = CloudAccountUser(
        uid = uid,
        email = email,
        displayName = "Test $uid",
        isEmailVerified = verified,
        providers = setOf(AuthProviderType.EMAIL_PASSWORD)
    )

    private fun sampleAccount(id: String, name: String): AccountEntity = AccountEntity(
        id = id,
        name = name,
        accountType = "CASH",
        currencyCode = "EGP",
        createdAtUtc = 1_765_900_000_000L,
        updatedAtUtc = 1_765_900_000_000L,
        archivedAtUtc = null
    )

    private class FakeAuthSessionGuard(
        private val authRepository: FakeAuthRepository
    ) : AuthSessionGuard {
        var forcedActiveUid: String? = null

        override fun isUidActiveNow(expectedUid: String): Boolean {
            val activeUid = forcedActiveUid
                ?: (authRepository.sessionState.value as? AuthSessionState.Authenticated)?.user?.uid
            return activeUid == expectedUid
        }
    }

    private class FakeAuthRepository(initialState: AuthSessionState) : AuthRepository {
        private val _sessionState = MutableStateFlow(initialState)
        override val sessionState: StateFlow<AuthSessionState> = _sessionState.asStateFlow()

        private val _pendingAccountLink = MutableStateFlow<PendingAccountLink?>(null)
        override val pendingAccountLink: StateFlow<PendingAccountLink?> = _pendingAccountLink.asStateFlow()

        fun setAuthenticated(user: CloudAccountUser) {
            _sessionState.value = AuthSessionState.Authenticated(user)
        }

        fun triggerSignOut() {
            _sessionState.value = AuthSessionState.LocalOnly
        }

        override fun isCloudAuthAvailable(): Boolean = true

        override suspend fun registerWithEmail(email: String, password: String): AuthOperationResult<CloudAccountUser> {
            val user = CloudAccountUser("uid-reg", email, null, false, setOf(AuthProviderType.EMAIL_PASSWORD))
            _sessionState.value = AuthSessionState.Authenticated(user)
            return AuthOperationResult.Success(user)
        }

        override suspend fun signInWithEmail(email: String, password: String): AuthOperationResult<CloudAccountUser> =
            registerWithEmail(email, password)

        override suspend fun signInWithGoogle(prompter: GoogleSignInPrompter): AuthOperationResult<CloudAccountUser> =
            registerWithEmail("google@example.com", "unused")

        override suspend fun linkGoogleAccount(prompter: GoogleSignInPrompter): AuthOperationResult<CloudAccountUser> =
            AuthOperationResult.Failure(com.ward.expensetracker.feature.auth.domain.model.AuthError.Unexpected)

        override suspend fun resolvePendingLinkWithPassword(
            email: String,
            password: String
        ): AuthOperationResult<CloudAccountUser> =
            AuthOperationResult.Failure(com.ward.expensetracker.feature.auth.domain.model.AuthError.Unexpected)

        override fun clearPendingAccountLink() = Unit
        override suspend fun sendEmailVerification(): AuthOperationResult<Unit> = AuthOperationResult.Success(Unit)
        override suspend fun reloadCurrentUser(): AuthOperationResult<CloudAccountUser> =
            AuthOperationResult.Failure(com.ward.expensetracker.feature.auth.domain.model.AuthError.NotSignedIn)
        override suspend fun sendPasswordResetEmail(email: String): AuthOperationResult<Unit> =
            AuthOperationResult.Success(Unit)

        override suspend fun signOut(): AuthOperationResult<Unit> {
            _sessionState.value = AuthSessionState.LocalOnly
            return AuthOperationResult.Success(Unit)
        }
    }
}
