package com.ward.expensetracker.core.dataspace

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.session.ExclusiveRestoreResult
import com.ward.expensetracker.core.session.SessionRestoreCoordinator
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class LocalDataSpaceManagerTest {
    private lateinit var context: Context
    private lateinit var metaStore: InMemoryDataSpaceMetaStore
    private lateinit var coordinator: SessionRestoreCoordinator
    private lateinit var migrator: LegacyDatabaseMigrator
    private lateinit var manager: LocalDataSpaceManager
    private val trackedDbFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        metaStore = InMemoryDataSpaceMetaStore()
        coordinator = SessionRestoreCoordinator()
        migrator = LegacyDatabaseMigrator(context, metaStore)
        manager = createManager()
        deleteKnownDbFiles()
    }

    @After
    fun tearDown() = runBlocking {
        manager.closeActiveSpace()
        deleteKnownDbFiles()
    }

    @Test
    fun `initialize runs legacy migration before opening guest database`() = runBlocking {
        val legacyFile = track(ExpenseTrackerDatabase.LEGACY_DATABASE_NAME)
        legacyFile.parentFile?.mkdirs()
        val rawDb = SQLiteDatabase.openOrCreateDatabase(legacyFile, null)
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `accounts` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`accountType` TEXT NOT NULL, `currencyCode` TEXT NOT NULL, " +
                "`createdAtUtc` INTEGER NOT NULL, `updatedAtUtc` INTEGER NOT NULL, " +
                "`archivedAtUtc` INTEGER, PRIMARY KEY(`id`))"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_archivedAtUtc` ON `accounts` (`archivedAtUtc`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
        rawDb.execSQL("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '36da53d0901badd76d83d37ffa558db2')")
        rawDb.execSQL(
            "INSERT INTO accounts VALUES ('legacy-acc', 'Migrated', 'CASH', 'EGP', 1, 1, NULL)"
        )
        rawDb.version = 1
        rawDb.close()

        val state = manager.initialize(initialUid = null)
        assertTrue(state is LocalDataSpaceState.Ready)
        assertFalse(legacyFile.exists())
        assertTrue(metaStore.isLegacyDbMigrated())

        val accounts = manager.readInCurrentSpace { db -> db.accountDao().getAll() }
        assertEquals(listOf("legacy-acc"), accounts.map { it.id })
    }

    @Test
    fun `switchToSpace waits for active lease to finish before closing old database`() = runBlocking {
        withTimeout(15_000L) {
            val ready = manager.initialize(initialUid = null) as LocalDataSpaceState.Ready
            val guestSpace = ready.space
            val leaseEntered = CompletableDeferred<Unit>()
            val releaseLease = CompletableDeferred<Unit>()
            val switchFinished = CompletableDeferred<Unit>()

            coroutineScope {
                val readJob = launch {
                    manager.writeInSpace(guestSpace.id, guestSpace.generation) { db ->
                        leaseEntered.complete(Unit)
                        releaseLease.await()
                        db.accountDao().insert(sampleAccount("acc-in-flight"))
                    }
                }

                leaseEntered.await()

                val switchJob = launch(Dispatchers.Default) {
                    val next = manager.switchToSpace(
                        requestedId = LocalDataSpaceId.Account("uid-a"),
                        currentAuthoritativeUid = { "uid-a" }
                    )
                    assertTrue(next is LocalDataSpaceState.Ready)
                    switchFinished.complete(Unit)
                }

                // Wait until gate transitions to closing (meaning switch is waiting on our lease).
                while (!guestSpace.leaseGate.isClosing()) {
                    yield()
                }
                assertFalse("Switch must NOT complete while write lease is active", switchFinished.isCompleted)

                releaseLease.complete(Unit)
                readJob.join()
                switchFinished.await()
                switchJob.join()
            }

            // Verify the in-flight write committed cleanly into Guest and is invisible to uid-a.
            val uidAAccounts = manager.readInCurrentSpace { it.accountDao().getAll() }
            assertTrue(uidAAccounts.isEmpty())

            manager.switchToSpace(LocalDataSpaceId.Guest, currentAuthoritativeUid = { null })
            val guestAccounts = manager.readInCurrentSpace { it.accountDao().getAll() }
            assertEquals(listOf("acc-in-flight"), guestAccounts.map { it.id })
        }
    }

    @Test
    fun `readInSpace throws DataSpaceChangedException when generation is stale`() = runBlocking {
        val initial = (manager.initialize(null) as LocalDataSpaceState.Ready).space
        manager.switchToSpace(LocalDataSpaceId.Account("uid-1"), currentAuthoritativeUid = { "uid-1" })

        try {
            manager.readInSpace(initial.id, initial.generation) { it.accountDao().getAll() }
            fail("Expected DataSpaceChangedException")
        } catch (_: DataSpaceChangedException) {
            // Expected
        }
    }

    @Test
    fun `readInSpace throws DataSpaceChangedException when space switches mid-read`() = runBlocking {
        withTimeout(15_000L) {
            val space = (manager.initialize(null) as LocalDataSpaceState.Ready).space
            val entered = CompletableDeferred<Unit>()
            val allowReturn = CompletableDeferred<Unit>()

            coroutineScope {
                val reader = launch {
                    try {
                        manager.readInSpace(space.id, space.generation) { db ->
                            entered.complete(Unit)
                            allowReturn.await()
                            db.accountDao().getAll()
                        }
                        fail("Expected DataSpaceChangedException after mid-read close")
                    } catch (_: DataSpaceChangedException) {
                        // Expected
                    }
                }

                entered.await()

                val switcher = launch(Dispatchers.Default) {
                    manager.switchToSpace(
                        LocalDataSpaceId.Account("uid-switch"),
                        currentAuthoritativeUid = { "uid-switch" }
                    )
                }

                while (!space.leaseGate.isClosing()) {
                    yield()
                }
                allowReturn.complete(Unit)
                reader.join()
                switcher.join()
            }
        }
    }

    @Test
    fun `writeInSpace rejects stale generation before touching database`() = runBlocking {
        val guest = (manager.initialize(null) as LocalDataSpaceState.Ready).space
        manager.switchToSpace(LocalDataSpaceId.Account("uid-w"), currentAuthoritativeUid = { "uid-w" })

        try {
            manager.writeInSpace(guest.id, guest.generation) { db ->
                db.accountDao().insert(sampleAccount("should-not-insert"))
            }
            fail("Expected DataSpaceChangedException")
        } catch (_: DataSpaceChangedException) {
            // Expected
        }

        assertTrue(manager.readInCurrentSpace { it.accountDao().getAll() }.isEmpty())
    }

    @Test
    fun `readBackupSnapshotForAccount rejects guest and UID mismatch`() = runBlocking {
        manager.initialize(null)
        try {
            manager.readBackupSnapshotForAccount(
                expectedUid = "uid-1",
                isExpectedUidActive = { true },
                block = { it.accountDao().getAll() }
            )
            fail("Expected DataSpaceUnauthorizedException on Guest space")
        } catch (_: DataSpaceUnauthorizedException) {
            // Expected
        }

        manager.switchToSpace(LocalDataSpaceId.Account("uid-1"), currentAuthoritativeUid = { "uid-1" })
        try {
            manager.readBackupSnapshotForAccount(
                expectedUid = "uid-2",
                isExpectedUidActive = { true },
                block = { it.accountDao().getAll() }
            )
            fail("Expected DataSpaceUnauthorizedException on UID mismatch")
        } catch (_: DataSpaceUnauthorizedException) {
            // Expected
        }

        val rows = manager.readBackupSnapshotForAccount(
            expectedUid = "uid-1",
            isExpectedUidActive = { true },
            block = { it.accountDao().getAll() }
        )
        assertTrue(rows.isEmpty())
    }

    @Test
    fun `runExclusiveRestore blocks switch until commit completes and aborts on mismatch`() = runBlocking {
        val ready = (manager.initialize("uid-r") as LocalDataSpaceState.Ready).space
        val aborted = manager.runExclusiveRestore(
            expectedId = ready.id,
            expectedGeneration = ready.generation,
            isExpectedSessionActive = { false },
            restoreBlock = { fail("Must not run when session changed") }
        )
        assertEquals(ExclusiveRestoreResult.SessionChanged, aborted)

        val restoreEntered = CompletableDeferred<Unit>()
        val finishRestore = CompletableDeferred<Unit>()
        val switchCompleted = CompletableDeferred<Unit>()

        coroutineScope {
            val restoreJob = launch {
                val res = manager.runExclusiveRestore(
                    expectedId = ready.id,
                    expectedGeneration = ready.generation,
                    isExpectedSessionActive = { true },
                    restoreBlock = { db ->
                        restoreEntered.complete(Unit)
                        finishRestore.await()
                        db.accountDao().insert(sampleAccount("restored-acc"))
                        "ok"
                    }
                )
                assertEquals(ExclusiveRestoreResult.Executed("ok"), res)
            }

            restoreEntered.await()

            val switchJob = launch {
                manager.switchToSpace(LocalDataSpaceId.Guest, currentAuthoritativeUid = { null })
                switchCompleted.complete(Unit)
            }

            assertFalse(switchCompleted.isCompleted)
            finishRestore.complete(Unit)
            restoreJob.join()
            switchCompleted.await()
            switchJob.join()
        }

        manager.switchToSpace(LocalDataSpaceId.Account("uid-r"), currentAuthoritativeUid = { "uid-r" })
        val restored = manager.readInCurrentSpace { it.accountDao().getAll() }
        assertEquals(listOf("restored-acc"), restored.map { it.id })
    }

    @Test
    fun `auth change mid-open closes newly opened DB and retries for authoritative UID`() = runBlocking {
        var authUid: String? = "uid-first"
        val openedNames = mutableListOf<String>()
        val retryingManager = LocalDataSpaceManager(
            context = context,
            metaStore = metaStore,
            legacyDatabaseMigrator = migrator,
            sessionRestoreCoordinator = coordinator,
            databaseOpener = { dbName ->
                openedNames.add(dbName)
                val db = ExpenseTrackerDatabase.create(context, dbName)
                if (openedNames.size == 1) {
                    // Simulate sign-in/switch occurring while uid-first DB is opening.
                    authUid = "uid-second"
                }
                db
            }
        )

        try {
            val state = retryingManager.initialize(
                initialUid = "uid-first",
                currentAuthoritativeUid = { authUid }
            )
            assertTrue(state is LocalDataSpaceState.Ready)
            assertEquals(LocalDataSpaceId.Account("uid-second"), (state as LocalDataSpaceState.Ready).space.id)
            assertEquals(2, openedNames.size)
            assertEquals(
                LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Account("uid-first")),
                openedNames[0]
            )
            assertEquals(
                LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Account("uid-second")),
                openedNames[1]
            )
        } finally {
            retryingManager.closeActiveSpace()
        }
    }

    @Test
    fun `failed database open transitions to OpenFailed without falling back to Guest or another UID`() = runBlocking {
        manager.initialize(null)
        manager.writeInCurrentSpace { it.accountDao().insert(sampleAccount("guest-only")) }

        val failingManager = LocalDataSpaceManager(
            context = context,
            metaStore = metaStore,
            legacyDatabaseMigrator = migrator,
            sessionRestoreCoordinator = coordinator,
            databaseOpener = { dbName ->
                if (dbName == LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Account("uid-bad"))) {
                    throw IllegalStateException("Simulated SQLite open failure")
                }
                ExpenseTrackerDatabase.create(context, dbName)
            }
        )
        try {
            val state = failingManager.switchToSpace(
                LocalDataSpaceId.Account("uid-bad"),
                currentAuthoritativeUid = { "uid-bad" }
            )
            assertTrue(state is LocalDataSpaceState.OpenFailed)
            assertEquals(LocalDataSpaceId.Account("uid-bad"), (state as LocalDataSpaceState.OpenFailed).targetId)
            assertEquals(null, failingManager.currentSpaceOrNull())
        } finally {
            failingManager.closeActiveSpace()
        }
    }

    @Test
    fun `observeWithLease drops emissions after space closes`() = runBlocking {
        val space = (manager.initialize(null) as LocalDataSpaceState.Ready).space
        val firstEmission = manager.observeWithLease(space) { it.accountDao().observeAll() }.first()
        assertTrue(firstEmission.isEmpty())

        manager.switchToSpace(LocalDataSpaceId.Account("uid-obs"), currentAuthoritativeUid = { "uid-obs" })
        val afterClose = manager.observeWithLease(space) { it.accountDao().observeAll() }.take(1).toList()
        assertTrue("Closed space must not emit values", afterClose.isEmpty())
    }

    @Test
    fun `inspectGuestDataSummary republishes Ready state when reopening Guest`() = runBlocking {
        val initial = (manager.initialize(null) as LocalDataSpaceState.Ready).space
        manager.writeInCurrentSpace { it.accountDao().insert(sampleAccount("guest-acc")) }

        val summary = manager.inspectGuestDataSummary()
        assertTrue(summary.hasUserAuthoredData)
        assertEquals(1, summary.counts.accounts)

        val currentState = manager.state.value
        assertTrue(currentState is LocalDataSpaceState.Ready)
        val reopened = (currentState as LocalDataSpaceState.Ready).space
        assertEquals(LocalDataSpaceId.Guest, reopened.id)
        assertTrue(reopened.generation > initial.generation)
    }

    @Test
    fun `linkGuestDataToAccount copies guest data with active connection resets guest and refuses overwrite`() = runBlocking {
        manager.initialize(null)
        manager.writeInCurrentSpace { db ->
            db.accountDao().insert(sampleAccount("guest-wallet"))
        }

        val outcome = manager.linkGuestDataToAccount("uid-link")
        assertEquals(GuestLinkOutcome.LinkedAndGuestReset, outcome)
        assertEquals(GuestLinkPhase.NONE, metaStore.readGuestLinkJournal().phase)
        assertEquals(LocalDataSpaceState.Initializing, manager.state.value)

        // Target account has exact Guest record.
        manager.switchToSpace(LocalDataSpaceId.Account("uid-link"), currentAuthoritativeUid = { "uid-link" })
        val targetAccounts = manager.readInCurrentSpace { it.accountDao().getAll() }
        assertEquals(listOf("guest-wallet"), targetAccounts.map { it.id })

        // Guest was reset cleanly to empty user data.
        val guestSummary = manager.inspectGuestDataSummary()
        assertFalse(guestSummary.hasUserAuthoredData)
        assertEquals(0, guestSummary.counts.accounts)

        // Repeated link attempt to existing target refuses overwrite.
        val repeatOutcome = manager.linkGuestDataToAccount("uid-link")
        assertEquals(GuestLinkOutcome.TargetAlreadyExists, repeatOutcome)
    }

    @Test
    fun `recoverPendingGuestLinkIfAny handles all crash phases idempotently`() = runBlocking {
        val uid = "uid-crash"
        val uidHash = LocalDataSpaceFileNaming.sha256Hex(uid)
        val guestFile = track(LocalDataSpaceFileNaming.GUEST_DATABASE_NAME)
        val targetName = LocalDataSpaceFileNaming.accountDatabaseNameForHash(uidHash)
        val targetFile = track(targetName)
        val tempName = targetName + LocalDataSpaceFileNaming.LINKING_TMP_SUFFIX
        val tempFile = track(tempName)

        // Phase SNAPSHOT_PENDING & COPYING: cleans .linking.tmp, leaves Guest intact.
        for (phase in listOf(GuestLinkPhase.SNAPSHOT_PENDING, GuestLinkPhase.COPYING)) {
            seedGuestAccount("guest-keep-$phase")
            tempFile.writeText("partial")
            metaStore.writeGuestLinkJournal(GuestLinkJournal(phase = phase, targetUidHash = uidHash))

            assertEquals(null, manager.recoverPendingGuestLinkIfAny())
            assertFalse(tempFile.exists())
            assertFalse(targetFile.exists())
            assertEquals(GuestLinkPhase.NONE, metaStore.readGuestLinkJournal().phase)
            assertTrue(readAccountsFromClosedFile(guestFile).any { it.id == "guest-keep-$phase" })
            deleteKnownDbFiles()
        }

        // Phase VERIFYING with corrupt temp: deletes temp, keeps Guest intact.
        seedGuestAccount("guest-verify-corrupt")
        tempFile.writeText("corrupt-bytes")
        metaStore.writeGuestLinkJournal(
            GuestLinkJournal(phase = GuestLinkPhase.VERIFYING, targetUidHash = uidHash)
        )
        assertEquals(null, manager.recoverPendingGuestLinkIfAny())
        assertFalse(tempFile.exists())
        assertFalse(targetFile.exists())
        assertEquals(GuestLinkPhase.NONE, metaStore.readGuestLinkJournal().phase)
        assertEquals(listOf("guest-verify-corrupt"), readAccountsFromClosedFile(guestFile).map { it.id })
        deleteKnownDbFiles()

        // Phase VERIFYING with valid temp: promotes temp -> target, resets Guest, clears journal.
        seedGuestAccount("guest-verify-ok")
        val verifyOkSnap = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
        assertEquals(null, SqliteClosedSnapshotHelper.copyQuiescedDatabaseFile(guestFile, tempFile))
        metaStore.writeGuestLinkJournal(
            GuestLinkJournal(
                phase = GuestLinkPhase.VERIFYING,
                targetUidHash = uidHash,
                expectedCounts = verifyOkSnap.recordCounts()
            )
        )
        assertEquals(null, manager.recoverPendingGuestLinkIfAny())
        assertFalse(tempFile.exists())
        assertTrue(targetFile.exists())
        assertEquals(listOf("guest-verify-ok"), readAccountsFromClosedFile(targetFile).map { it.id })
        assertFalse("Guest DB should be removed cleanly after verified promotion", guestFile.exists())
        assertEquals(GuestLinkPhase.NONE, metaStore.readGuestLinkJournal().phase)
        deleteKnownDbFiles()

        // Phase RENAMED with corrupt target: deletes corrupt target, preserves Guest, returns error.
        seedGuestAccount("guest-renamed-corrupt")
        targetFile.writeText("corrupt-target")
        metaStore.writeGuestLinkJournal(
            GuestLinkJournal(phase = GuestLinkPhase.RENAMED, targetUidHash = uidHash)
        )
        val renamedErr = manager.recoverPendingGuestLinkIfAny()
        assertEquals(DataSpaceError.VerificationFailed, renamedErr)
        assertFalse(targetFile.exists())
        assertEquals(listOf("guest-renamed-corrupt"), readAccountsFromClosedFile(guestFile).map { it.id })
        assertEquals(GuestLinkPhase.NONE, metaStore.readGuestLinkJournal().phase)
        deleteKnownDbFiles()

        // Phase RENAMED with valid target: resets Guest and clears journal.
        seedGuestAccount("guest-renamed-ok")
        val renamedOkSnap = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
        assertEquals(null, SqliteClosedSnapshotHelper.copyQuiescedDatabaseFile(guestFile, targetFile))
        metaStore.writeGuestLinkJournal(
            GuestLinkJournal(
                phase = GuestLinkPhase.RENAMED,
                targetUidHash = uidHash,
                expectedCounts = renamedOkSnap.recordCounts()
            )
        )
        assertEquals(null, manager.recoverPendingGuestLinkIfAny())
        assertTrue(targetFile.exists())
        assertEquals(listOf("guest-renamed-ok"), readAccountsFromClosedFile(targetFile).map { it.id })
        assertFalse("Guest DB should be removed cleanly after verified rename", guestFile.exists())
        assertEquals(GuestLinkPhase.NONE, metaStore.readGuestLinkJournal().phase)
        deleteKnownDbFiles()

        // Phases TARGET_COMMITTED and RESETTING_GUEST: finish Guest reset and clear journal.
        for (phase in listOf(GuestLinkPhase.TARGET_COMMITTED, GuestLinkPhase.RESETTING_GUEST)) {
            seedGuestAccount("guest-reset-$phase")
            assertEquals(null, SqliteClosedSnapshotHelper.copyQuiescedDatabaseFile(guestFile, targetFile))
            tempFile.writeText("leftover")
            metaStore.writeGuestLinkJournal(GuestLinkJournal(phase = phase, targetUidHash = uidHash))

            assertEquals(null, manager.recoverPendingGuestLinkIfAny())
            assertFalse(tempFile.exists())
            assertTrue(targetFile.exists())
            assertFalse("Guest DB should be removed cleanly during reset recovery", guestFile.exists())
            assertEquals(GuestLinkPhase.NONE, metaStore.readGuestLinkJournal().phase)
            deleteKnownDbFiles()
        }
    }

    private suspend fun seedGuestAccount(accountId: String) {
        val guestName = LocalDataSpaceFileNaming.GUEST_DATABASE_NAME
        track(guestName)
        val db = ExpenseTrackerDatabase.create(context, guestName)
        try {
            db.accountDao().insert(sampleAccount(accountId))
        } finally {
            db.close()
        }
        SqliteClosedSnapshotHelper.checkpointAndQuiesceClosedFile(
            SqliteClosedSnapshotHelper.databaseFile(context, guestName)
        )
    }

    private fun readAccountsFromClosedFile(file: File): List<AccountEntity> =
        SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(file).accounts

    private fun sampleAccount(id: String): AccountEntity = AccountEntity(
        id = id,
        name = "Account $id",
        accountType = "CASH",
        currencyCode = "EGP",
        createdAtUtc = 1000L,
        updatedAtUtc = 1000L,
        archivedAtUtc = null
    )

    private fun createManager(): LocalDataSpaceManager = LocalDataSpaceManager(
        context = context,
        metaStore = metaStore,
        legacyDatabaseMigrator = migrator,
        sessionRestoreCoordinator = coordinator,
        databaseOpener = { dbName ->
            track(dbName)
            ExpenseTrackerDatabase.create(context, dbName)
        }
    )

    private fun track(dbName: String): File =
        SqliteClosedSnapshotHelper.databaseFile(context, dbName).also { trackedDbFiles.add(it) }

    private fun deleteKnownDbFiles() {
        val fixed = listOf(
            ExpenseTrackerDatabase.LEGACY_DATABASE_NAME,
            LocalDataSpaceFileNaming.GUEST_DATABASE_NAME
        ).map { SqliteClosedSnapshotHelper.databaseFile(context, it) }
        (fixed + trackedDbFiles).distinct().forEach {
            SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(it)
        }
        trackedDbFiles.clear()
        val dbDir = SqliteClosedSnapshotHelper.databaseDirectory(context)
        dbDir.listFiles()?.filter { it.name.startsWith("expense_tracker") }?.forEach { it.delete() }
    }
}

internal class InMemoryDataSpaceMetaStore : DataSpaceMetaStore {
    private var migrated = false
    private var journal = GuestLinkJournal(phase = GuestLinkPhase.NONE)

    override suspend fun isLegacyDbMigrated(): Boolean = migrated

    override suspend fun setLegacyDbMigrated(migrated: Boolean) {
        this.migrated = migrated
    }

    override suspend fun readGuestLinkJournal(): GuestLinkJournal = journal

    override suspend fun writeGuestLinkJournal(journal: GuestLinkJournal) {
        this.journal = journal
    }

    override suspend fun clearGuestLinkJournal() {
        this.journal = GuestLinkJournal(phase = GuestLinkPhase.NONE)
    }
}
