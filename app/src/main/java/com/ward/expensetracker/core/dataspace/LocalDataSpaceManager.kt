package com.ward.expensetracker.core.dataspace

import android.content.Context
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.session.ExclusiveRestoreResult
import com.ward.expensetracker.core.session.SessionRestoreCoordinator
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Single lifecycle owner and database factory for isolated local data spaces (Guest + per-UID).
 *
 * Guarantees:
 * - Runs [LegacyDatabaseMigrator] and recovers any incomplete [GuestLinkJournal] before opening
 *   any Room database.
 * - Keeps at most one [ExpenseTrackerDatabase] open at steady state.
 * - Never closes a database while any leased read, write, Flow, or restore transaction is active.
 * - Protects reactive reads, one-shot reads, writes, backup reads, and exclusive restores with
 *   generation-checked leases.
 * - Never falls back to another user's or Guest's database if opening a target database fails.
 */
@Singleton
class LocalDataSpaceManager internal constructor(
    private val context: Context,
    private val metaStore: DataSpaceMetaStore,
    private val legacyDatabaseMigrator: LegacyDatabaseMigrator,
    private val sessionRestoreCoordinator: SessionRestoreCoordinator,
    private val databaseOpener: (String) -> ExpenseTrackerDatabase
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        metaStore: DataSpaceMetaStore,
        legacyDatabaseMigrator: LegacyDatabaseMigrator,
        sessionRestoreCoordinator: SessionRestoreCoordinator
    ) : this(
        context = context.applicationContext,
        metaStore = metaStore,
        legacyDatabaseMigrator = legacyDatabaseMigrator,
        sessionRestoreCoordinator = sessionRestoreCoordinator,
        databaseOpener = { dbName -> ExpenseTrackerDatabase.create(context, dbName) }
    )

    private val stateLock = Any()
    private val generationCounter = AtomicLong(0L)
    private var currentSpace: ActiveDataSpace? = null

    private val _state = MutableStateFlow<LocalDataSpaceState>(LocalDataSpaceState.Initializing)
    val state: StateFlow<LocalDataSpaceState> = _state.asStateFlow()

    fun currentGeneration(): Long = synchronized(stateLock) { currentSpace?.generation ?: 0L }

    fun currentSpaceOrNull(): ActiveDataSpace? = synchronized(stateLock) { currentSpace }

    fun hasAccountDatabase(uid: String): Boolean {
        val dbName = LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Account(uid))
        return SqliteClosedSnapshotHelper.databaseFile(context, dbName).exists()
    }

    /**
     * Emits each ready [ActiveDataSpace]. Callers that hold Room leases across transitions should
     * prefer [observeInActiveSpace] so active flows are cancelled immediately when state enters
     * [LocalDataSpaceState.Transitioning], preventing `awaitDrained()` deadlocks.
     */
    fun observeActiveSpace(): Flow<ActiveDataSpace> =
        _state.filterIsInstance<LocalDataSpaceState.Ready>().map { it.space }

    /**
     * Observes a reactive Room [Flow] against whichever [ActiveDataSpace] is currently ready.
     *
     * - Cancels the previous space's collector (releasing its lease) immediately when state moves
     *   to [LocalDataSpaceState.Transitioning], [LocalDataSpaceState.OpenFailed], or
     *   [LocalDataSpaceState.MigrationFailed].
     * - Emits nothing while [LocalDataSpaceState.Initializing] or
     *   [LocalDataSpaceState.Transitioning].
     * - Propagates [DataSpaceOperationFailedException] on open/migration failures without ever
     *   falling back to Guest or another user's database.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T> observeInActiveSpace(
        flowFactory: (ExpenseTrackerDatabase) -> Flow<T>
    ): Flow<T> = _state.flatMapLatest { currentState ->
        when (currentState) {
            is LocalDataSpaceState.Ready -> observeWithLease(currentState.space, flowFactory)
            LocalDataSpaceState.Initializing,
            is LocalDataSpaceState.Transitioning -> emptyFlow()
            is LocalDataSpaceState.MigrationFailed -> flow {
                throw DataSpaceOperationFailedException(currentState.error)
            }
            is LocalDataSpaceState.OpenFailed -> flow {
                throw DataSpaceOperationFailedException(currentState.error)
            }
        }
    }

    /**
     * Runs legacy database migration and interrupted Guest-link recovery under `sessionMutex`
     * without opening any target Room database yet. Allows startup coordination to decide whether
     * to prompt for Guest-to-Account linking before creating an empty account database file.
     */
    suspend fun prepareForStartup(): DataSpaceError? =
        sessionRestoreCoordinator.withSessionTransitionLock {
            val migration = legacyDatabaseMigrator.migrateIfNeeded()
            if (migration is LegacyMigrationResult.Failure) {
                publishState(LocalDataSpaceState.MigrationFailed(migration.error))
                return@withSessionTransitionLock migration.error
            }

            val recoveryError = recoverPendingGuestLinkIfAny()
            if (recoveryError != null) {
                publishState(LocalDataSpaceState.MigrationFailed(recoveryError))
                return@withSessionTransitionLock recoveryError
            }
            null
        }

    /**
     * Initializes legacy migration and crash recovery, then opens the database for [initialUid]
     * (`null` = Guest). Safe to call repeatedly after a retryable failure.
     */
    suspend fun initialize(
        initialUid: String?,
        currentAuthoritativeUid: () -> String? = { initialUid }
    ): LocalDataSpaceState = sessionRestoreCoordinator.withSessionTransitionLock {
        val migration = legacyDatabaseMigrator.migrateIfNeeded()
        if (migration is LegacyMigrationResult.Failure) {
            return@withSessionTransitionLock publishState(
                LocalDataSpaceState.MigrationFailed(migration.error)
            )
        }

        val recoveryError = recoverPendingGuestLinkIfAny()
        if (recoveryError != null) {
            return@withSessionTransitionLock publishState(
                LocalDataSpaceState.MigrationFailed(recoveryError)
            )
        }

        val targetId = currentAuthoritativeUid().toDataSpaceId()
        openAndSwitchLocked(
            requestedId = targetId,
            currentAuthoritativeUid = currentAuthoritativeUid
        )
    }

    /**
     * Executes the safe shutdown + drain + close + open + verify-auth sequence to transition to
     * [requestedId]. Never falls back to another database if opening [requestedId] fails.
     */
    suspend fun switchToSpace(
        requestedId: LocalDataSpaceId,
        currentAuthoritativeUid: () -> String?
    ): LocalDataSpaceState = sessionRestoreCoordinator.withSessionTransitionLock {
        openAndSwitchLocked(
            requestedId = requestedId,
            currentAuthoritativeUid = currentAuthoritativeUid
        )
    }

    /**
     * Collects a reactive Room [Flow] from [space] while holding a lease, dropping any late
     * emission if the space closes or advances generation before delivery.
     */
    fun <T> observeWithLease(
        space: ActiveDataSpace,
        flowFactory: (ExpenseTrackerDatabase) -> Flow<T>
    ): Flow<T> = flow {
        if (!space.leaseGate.tryAcquireLease()) {
            return@flow
        }
        try {
            flowFactory(space.database).collect { value ->
                if (!space.leaseGate.isClosing() && isCurrentSpace(space)) {
                    emit(value)
                }
            }
        } finally {
            space.leaseGate.releaseLease()
        }
    }

    /**
     * Lease-protected one-shot read bound to `(expectedId, expectedGeneration)`.
     * Does NOT acquire `sessionMutex`, allowing concurrent reads inside the active space.
     * Throws [DataSpaceChangedException] if the space changed before reading OR before returning.
     */
    suspend fun <T> readInSpace(
        expectedId: LocalDataSpaceId,
        expectedGeneration: Long,
        block: suspend (ExpenseTrackerDatabase) -> T
    ): T {
        val space = acquireExpectedSpace(expectedId, expectedGeneration)
        return try {
            val result = block(space.database)
            if (space.leaseGate.isClosing() || !isCurrentSpace(space)) {
                throw DataSpaceChangedException()
            }
            result
        } finally {
            space.leaseGate.releaseLease()
        }
    }

    /** Convenience overload capturing the current ready space token at call entry. */
    suspend fun <T> readInCurrentSpace(
        block: suspend (ExpenseTrackerDatabase) -> T
    ): T {
        val current = requireReadySpace()
        return readInSpace(current.id, current.generation, block)
    }

    /**
     * Lease-protected write/mutation bound to `(expectedId, expectedGeneration)`.
     * Throws [DataSpaceChangedException] before touching Room if stale or closing.
     */
    suspend fun <T> writeInSpace(
        expectedId: LocalDataSpaceId,
        expectedGeneration: Long,
        block: suspend (ExpenseTrackerDatabase) -> T
    ): T {
        val space = acquireExpectedSpace(expectedId, expectedGeneration)
        return try {
            block(space.database)
        } finally {
            space.leaseGate.releaseLease()
        }
    }

    /** Convenience overload capturing the current ready space token at call entry. */
    suspend fun <T> writeInCurrentSpace(
        block: suspend (ExpenseTrackerDatabase) -> T
    ): T {
        val current = requireReadySpace()
        return writeInSpace(current.id, current.generation, block)
    }

    /**
     * Lease-protected snapshot read for local backup export, re-verifying generation before
     * returning the result.
     */
    suspend fun <T> readBackupSnapshot(
        expectedId: LocalDataSpaceId,
        expectedGeneration: Long,
        block: suspend (ExpenseTrackerDatabase) -> T
    ): T = readInSpace(expectedId, expectedGeneration, block)

    /**
     * Dedicated entry point for Cloud Backup operations. Rejects `Guest` and any UID mismatch.
     */
    suspend fun <T> readBackupSnapshotForAccount(
        expectedUid: String,
        isExpectedUidActive: () -> Boolean,
        block: suspend (ExpenseTrackerDatabase) -> T
    ): T {
        val targetId = LocalDataSpaceId.Account(expectedUid)
        val current = requireReadySpace()
        if (current.id != targetId || !isExpectedUidActive()) {
            throw DataSpaceUnauthorizedException("Active data space does not match account UID")
        }
        return readInSpace(targetId, current.generation) { db ->
            if (!isExpectedUidActive()) {
                throw DataSpaceChangedException()
            }
            block(db)
        }
    }

    /**
     * Exclusive atomic restore serialized with auth transitions and DB switches via
     * [SessionRestoreCoordinator]. Blocks sign-out/switch until the transaction finishes or
     * rolls back inside `NonCancellable`.
     */
    suspend fun <T> runExclusiveRestore(
        expectedId: LocalDataSpaceId,
        expectedGeneration: Long,
        isExpectedSessionActive: () -> Boolean = { true },
        restoreBlock: suspend (ExpenseTrackerDatabase) -> T
    ): ExclusiveRestoreResult<T> = sessionRestoreCoordinator.runExclusiveRestore(
        isExpectedSessionActive = {
            if (!isExpectedSessionActive()) return@runExclusiveRestore false
            val current = synchronized(stateLock) { currentSpace } ?: return@runExclusiveRestore false
            current.id == expectedId &&
                current.generation == expectedGeneration &&
                !current.leaseGate.isClosing()
        },
        restoreBlock = {
            val space = acquireExpectedSpace(expectedId, expectedGeneration)
            try {
                restoreBlock(space.database)
            } finally {
                space.leaseGate.releaseLease()
            }
        }
    )

    /** Inspects the Guest database file (read-only) to determine whether linking should be offered. */
    suspend fun inspectGuestDataSummary(): GuestDataSummary = withContext(Dispatchers.IO) {
        val guestName = LocalDataSpaceFileNaming.GUEST_DATABASE_NAME
        val guestFile = SqliteClosedSnapshotHelper.databaseFile(context, guestName)
        if (!guestFile.exists()) {
            return@withContext GuestDataSummary(
                counts = DataSpaceRecordCounts(0, 0, 0, 0, 0),
                hasUserAuthoredData = false
            )
        }
        sessionRestoreCoordinator.withSessionTransitionLock {
            val wasGuestOpen = synchronized(stateLock) { currentSpace?.id == LocalDataSpaceId.Guest }
            if (wasGuestOpen) {
                publishState(LocalDataSpaceState.Transitioning(LocalDataSpaceId.Guest))
                drainAndCloseCurrentSpaceLocked()
            }
            try {
                SqliteClosedSnapshotHelper.checkpointAndQuiesceClosedFile(guestFile)
                val snapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
                SqliteClosedSnapshotHelper.computeGuestDataSummary(snapshot)
            } finally {
                if (wasGuestOpen) {
                    try {
                        val reopened = databaseOpener(guestName)
                        val space = newActiveSpace(LocalDataSpaceId.Guest, guestName, reopened)
                        setActiveSpaceLocked(space)
                        publishState(LocalDataSpaceState.Ready(space))
                    } catch (_: Exception) {
                        publishState(
                            LocalDataSpaceState.OpenFailed(
                                targetId = LocalDataSpaceId.Guest,
                                error = DataSpaceError.DatabaseOpenFailed
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * Crash-safe Guest-to-Account migration copying Guest DB to `Account(targetUid)`, verifying
     * integrity + FKs + exact rows, persisting durable completion marker, and resetting Guest DB
     * ONLY after target verification and marker persistence succeed.
     */
    suspend fun linkGuestDataToAccount(targetUid: String): GuestLinkOutcome =
        sessionRestoreCoordinator.withSessionTransitionLock {
            withContext(Dispatchers.IO) {
                val targetId = LocalDataSpaceId.Account(targetUid)
                val targetHash = LocalDataSpaceFileNaming.sha256Hex(targetUid)
                val targetName = LocalDataSpaceFileNaming.accountDatabaseNameForHash(targetHash)
                val guestName = LocalDataSpaceFileNaming.GUEST_DATABASE_NAME
                val tempName = targetName + LocalDataSpaceFileNaming.LINKING_TMP_SUFFIX

                val guestFile = SqliteClosedSnapshotHelper.databaseFile(context, guestName)
                val targetFile = SqliteClosedSnapshotHelper.databaseFile(context, targetName)
                val tempFile = SqliteClosedSnapshotHelper.databaseFile(context, tempName)

                val existingJournal = metaStore.readGuestLinkJournal()
                if (existingJournal.phase != GuestLinkPhase.NONE) {
                    drainAndCloseCurrentSpaceLocked()
                    publishState(LocalDataSpaceState.Transitioning(targetId))
                    val recovered = recoverPendingGuestLinkIfAny()
                    if (recovered != null) {
                        publishState(LocalDataSpaceState.Initializing)
                        return@withContext GuestLinkOutcome.Failure(recovered)
                    }
                    if (existingJournal.targetUidHash == targetHash && targetFile.exists()) {
                        publishState(LocalDataSpaceState.Initializing)
                        return@withContext GuestLinkOutcome.LinkedAndGuestReset
                    }
                }

                // Never merge or overwrite an existing target account database.
                if (targetFile.exists()) {
                    return@withContext GuestLinkOutcome.TargetAlreadyExists
                }

                drainAndCloseCurrentSpaceLocked()
                publishState(LocalDataSpaceState.Transitioning(targetId))

                if (!guestFile.exists()) {
                    publishState(LocalDataSpaceState.Initializing)
                    return@withContext GuestLinkOutcome.GuestEmptyNoLinkNeeded
                }

                // Quiesce & checkpoint Guest DB before inspecting or copying.
                when (val cp = SqliteClosedSnapshotHelper.checkpointAndQuiesceClosedFile(guestFile)) {
                    CheckpointResult.Success -> Unit
                    CheckpointResult.BusyOrIncomplete -> {
                        publishState(LocalDataSpaceState.Initializing)
                        return@withContext GuestLinkOutcome.Failure(DataSpaceError.CheckpointFailed)
                    }
                    is CheckpointResult.Failure -> {
                        publishState(LocalDataSpaceState.Initializing)
                        return@withContext GuestLinkOutcome.Failure(cp.error)
                    }
                }

                val snapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
                val summary = SqliteClosedSnapshotHelper.computeGuestDataSummary(snapshot)
                if (!summary.hasUserAuthoredData) {
                    publishState(LocalDataSpaceState.Initializing)
                    return@withContext GuestLinkOutcome.GuestEmptyNoLinkNeeded
                }

                try {
                    // Phase 1: SNAPSHOT_PENDING
                    metaStore.writeGuestLinkJournal(
                        GuestLinkJournal(
                            phase = GuestLinkPhase.SNAPSHOT_PENDING,
                            targetUidHash = targetHash,
                            expectedCounts = summary.counts,
                            startedAtEpochMs = System.currentTimeMillis()
                        )
                    )

                    // Phase 2: COPYING
                    metaStore.writeGuestLinkJournal(
                        GuestLinkJournal(
                            phase = GuestLinkPhase.COPYING,
                            targetUidHash = targetHash,
                            expectedCounts = summary.counts
                        )
                    )
                    val copyError = SqliteClosedSnapshotHelper.copyQuiescedDatabaseFile(
                        sourceFile = guestFile,
                        destFile = tempFile
                    )
                    if (copyError != null) {
                        metaStore.clearGuestLinkJournal()
                        publishState(LocalDataSpaceState.Initializing)
                        return@withContext GuestLinkOutcome.Failure(copyError)
                    }

                    // Phase 3: VERIFYING
                    metaStore.writeGuestLinkJournal(
                        GuestLinkJournal(
                            phase = GuestLinkPhase.VERIFYING,
                            targetUidHash = targetHash,
                            expectedCounts = summary.counts
                        )
                    )
                    val verify = SqliteClosedSnapshotHelper.migrateAndVerifyCandidate(
                        context = context,
                        candidateDbName = tempName,
                        sourceSnapshot = snapshot,
                        strictExactMatch = true
                    )
                    if (verify is VerificationResult.Invalid) {
                        SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
                        metaStore.clearGuestLinkJournal()
                        publishState(LocalDataSpaceState.Initializing)
                        return@withContext GuestLinkOutcome.Failure(verify.error)
                    }

                    // Phase 4: RENAMED (atomic rename)
                    if (!SqliteClosedSnapshotHelper.atomicRenameDatabase(tempFile, targetFile)) {
                        SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
                        metaStore.clearGuestLinkJournal()
                        publishState(LocalDataSpaceState.Initializing)
                        return@withContext GuestLinkOutcome.Failure(DataSpaceError.CopyFailed)
                    }
                    metaStore.writeGuestLinkJournal(
                        GuestLinkJournal(
                            phase = GuestLinkPhase.RENAMED,
                            targetUidHash = targetHash,
                            expectedCounts = summary.counts
                        )
                    )

                    // Phase 5: TARGET_COMMITTED (durable completion recorded BEFORE Guest reset!)
                    metaStore.writeGuestLinkJournal(
                        GuestLinkJournal(
                            phase = GuestLinkPhase.TARGET_COMMITTED,
                            targetUidHash = targetHash,
                            expectedCounts = summary.counts
                        )
                    )

                    // Phase 6: RESETTING_GUEST
                    metaStore.writeGuestLinkJournal(
                        GuestLinkJournal(
                            phase = GuestLinkPhase.RESETTING_GUEST,
                            targetUidHash = targetHash,
                            expectedCounts = summary.counts
                        )
                    )
                    resetGuestDatabaseCleanly(guestFile)

                    // Phase 7: NONE (complete)
                    metaStore.clearGuestLinkJournal()
                    publishState(LocalDataSpaceState.Initializing)
                    GuestLinkOutcome.LinkedAndGuestReset
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    publishState(LocalDataSpaceState.Initializing)
                    GuestLinkOutcome.Failure(DataSpaceError.Unexpected)
                }
            }
        }

    /**
     * Completes or rolls back any interrupted [GuestLinkJournal] phase idempotently before
     * opening normal databases. Must be called under `sessionMutex`.
     */
    internal suspend fun recoverPendingGuestLinkIfAny(): DataSpaceError? =
        withContext(Dispatchers.IO) {
            val journal = metaStore.readGuestLinkJournal()
            if (journal.phase == GuestLinkPhase.NONE) return@withContext null

            val guestName = LocalDataSpaceFileNaming.GUEST_DATABASE_NAME
            val guestFile = SqliteClosedSnapshotHelper.databaseFile(context, guestName)
            val uidHash = journal.targetUidHash
            if (uidHash == null) {
                metaStore.clearGuestLinkJournal()
                return@withContext null
            }

            val targetName = try {
                LocalDataSpaceFileNaming.accountDatabaseNameForHash(uidHash)
            } catch (_: IllegalArgumentException) {
                metaStore.clearGuestLinkJournal()
                return@withContext null
            }
            val targetFile = SqliteClosedSnapshotHelper.databaseFile(context, targetName)
            val tempName = targetName + LocalDataSpaceFileNaming.LINKING_TMP_SUFFIX
            val tempFile = SqliteClosedSnapshotHelper.databaseFile(context, tempName)

            when (journal.phase) {
                GuestLinkPhase.NONE -> null

                GuestLinkPhase.SNAPSHOT_PENDING,
                GuestLinkPhase.COPYING -> {
                    SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
                    metaStore.clearGuestLinkJournal()
                    null
                }

                GuestLinkPhase.VERIFYING -> {
                    if (!tempFile.exists()) {
                        metaStore.clearGuestLinkJournal()
                        return@withContext null
                    }
                    val verify = SqliteClosedSnapshotHelper.verifyStandaloneV5File(
                        context = context,
                        databaseName = tempName,
                        expectedCounts = journal.expectedCounts
                    )
                    if (verify is VerificationResult.Invalid) {
                        SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
                        metaStore.clearGuestLinkJournal()
                        return@withContext null
                    }
                    if (!SqliteClosedSnapshotHelper.atomicRenameDatabase(tempFile, targetFile)) {
                        SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
                        metaStore.clearGuestLinkJournal()
                        return@withContext DataSpaceError.CopyFailed
                    }
                    metaStore.writeGuestLinkJournal(
                        journal.copy(phase = GuestLinkPhase.TARGET_COMMITTED)
                    )
                    metaStore.writeGuestLinkJournal(
                        journal.copy(phase = GuestLinkPhase.RESETTING_GUEST)
                    )
                    resetGuestDatabaseCleanly(guestFile)
                    metaStore.clearGuestLinkJournal()
                    null
                }

                GuestLinkPhase.RENAMED -> {
                    SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
                    val verify = SqliteClosedSnapshotHelper.verifyStandaloneV5File(
                        context = context,
                        databaseName = targetName,
                        expectedCounts = journal.expectedCounts
                    )
                    if (verify is VerificationResult.Invalid) {
                        // Do NOT reset Guest if renamed target failed verification.
                        SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(targetFile)
                        metaStore.clearGuestLinkJournal()
                        return@withContext verify.error
                    }
                    metaStore.writeGuestLinkJournal(
                        journal.copy(phase = GuestLinkPhase.TARGET_COMMITTED)
                    )
                    metaStore.writeGuestLinkJournal(
                        journal.copy(phase = GuestLinkPhase.RESETTING_GUEST)
                    )
                    resetGuestDatabaseCleanly(guestFile)
                    metaStore.clearGuestLinkJournal()
                    null
                }

                GuestLinkPhase.TARGET_COMMITTED,
                GuestLinkPhase.RESETTING_GUEST -> {
                    SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
                    resetGuestDatabaseCleanly(guestFile)
                    metaStore.clearGuestLinkJournal()
                    null
                }
            }
        }

    /** Closes any currently open database cleanly (primarily for tests and process teardown). */
    suspend fun closeActiveSpace() = sessionRestoreCoordinator.withSessionTransitionLock {
        drainAndCloseCurrentSpaceLocked()
        publishState(LocalDataSpaceState.Initializing)
    }

    private suspend fun openAndSwitchLocked(
        requestedId: LocalDataSpaceId,
        currentAuthoritativeUid: () -> String?
    ): LocalDataSpaceState {
        var desiredId = requestedId
        repeat(MAX_AUTH_RACE_RETRIES) {
            val existing = synchronized(stateLock) { currentSpace }
            if (existing != null && existing.id == desiredId && !existing.leaseGate.isClosing()) {
                return publishState(LocalDataSpaceState.Ready(existing))
            }

            publishState(LocalDataSpaceState.Transitioning(desiredId))
            drainAndCloseCurrentSpaceLocked()

            val dbName = LocalDataSpaceFileNaming.databaseNameFor(desiredId)
            val openedDb = try {
                withContext(Dispatchers.IO) {
                    databaseOpener(dbName)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Fail closed: NEVER fall back to another user's or Guest's database.
                return publishState(
                    LocalDataSpaceState.OpenFailed(
                        targetId = desiredId,
                        error = DataSpaceError.DatabaseOpenFailed
                    )
                )
            }

            // Re-check authoritative UID after opening DB in case auth shifted mid-open.
            val authoritativeId = currentAuthoritativeUid().toDataSpaceId()
            if (authoritativeId != desiredId) {
                safeCloseDatabase(openedDb)
                desiredId = authoritativeId
                return@repeat
            }

            val space = newActiveSpace(desiredId, dbName, openedDb)
            setActiveSpaceLocked(space)
            return publishState(LocalDataSpaceState.Ready(space))
        }
        return publishState(
            LocalDataSpaceState.OpenFailed(
                targetId = desiredId,
                error = DataSpaceError.DatabaseOpenFailed
            )
        )
    }

    private suspend fun drainAndCloseCurrentSpaceLocked() {
        val space = synchronized(stateLock) {
            currentSpace.also { currentSpace = null }
        } ?: return
        space.leaseGate.awaitDrained()
        safeCloseDatabase(space.database)
    }

    private fun resetGuestDatabaseCleanly(guestFile: File) {
        SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(guestFile)
    }

    private fun acquireExpectedSpace(
        expectedId: LocalDataSpaceId,
        expectedGeneration: Long
    ): ActiveDataSpace {
        val space = synchronized(stateLock) {
            val active = currentSpace ?: throw DataSpaceNotReadyException(_state.value)
            if (active.id != expectedId || active.generation != expectedGeneration) {
                throw DataSpaceChangedException()
            }
            if (!active.leaseGate.tryAcquireLease()) {
                throw DataSpaceChangedException()
            }
            active
        }
        return space
    }

    private fun requireReadySpace(): ActiveDataSpace = synchronized(stateLock) {
        currentSpace ?: throw DataSpaceNotReadyException(_state.value)
    }

    private fun isCurrentSpace(space: ActiveDataSpace): Boolean = synchronized(stateLock) {
        val active = currentSpace
        active != null && active.id == space.id && active.generation == space.generation
    }

    private fun newActiveSpace(
        id: LocalDataSpaceId,
        databaseName: String,
        database: ExpenseTrackerDatabase
    ): ActiveDataSpace = ActiveDataSpace(
        id = id,
        generation = generationCounter.incrementAndGet(),
        databaseName = databaseName,
        database = database,
        leaseGate = SpaceLeaseGate()
    )

    private fun setActiveSpaceLocked(space: ActiveDataSpace) {
        synchronized(stateLock) {
            currentSpace = space
        }
    }

    private fun publishState(next: LocalDataSpaceState): LocalDataSpaceState {
        _state.value = next
        return next
    }

    private fun safeCloseDatabase(database: ExpenseTrackerDatabase) {
        try {
            database.close()
        } catch (_: Exception) {
            // Best-effort close on aborted/failed open must not crash or hide root cause.
        }
    }

    private fun String?.toDataSpaceId(): LocalDataSpaceId =
        if (this.isNullOrBlank()) LocalDataSpaceId.Guest else LocalDataSpaceId.Account(this)

    private companion object {
        const val MAX_AUTH_RACE_RETRIES = 3
    }
}
