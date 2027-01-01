package com.ward.expensetracker.core.session

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface ExclusiveRestoreResult<out T> {
    data object SessionChanged : ExclusiveRestoreResult<Nothing>
    data class Executed<T>(val value: T) : ExclusiveRestoreResult<T>
}

/**
 * Coordinates auth session transitions, data-space switches, and exclusive Room restore
 * transactions using a single non-reentrant [Mutex].
 *
 * Lock-order invariant:
 * - Code executing inside [withSessionTransitionLock] or [runExclusiveRestore] MUST NEVER
 *   re-enter [SessionRestoreCoordinator] or call suspending auth methods that acquire this lock.
 * - Normal read/write operations use [com.ward.expensetracker.core.dataspace.SpaceLeaseGate]
 *   instead of this mutex so concurrent reads are never blocked globally.
 */
@Singleton
class SessionRestoreCoordinator @Inject constructor() {
    private val sessionMutex = Mutex()

    suspend fun <T> withSessionTransitionLock(block: suspend () -> T): T =
        sessionMutex.withLock { block() }

    /**
     * Atomically verifies the active session/space predicate under [sessionMutex] and holds the
     * lock across [restoreBlock] inside [NonCancellable] so sign-out, account switching, or DB
     * closing cannot complete until the critical Room transaction finishes or rolls back.
     */
    suspend fun <T> runExclusiveRestore(
        isExpectedSessionActive: () -> Boolean,
        restoreBlock: suspend () -> T
    ): ExclusiveRestoreResult<T> = sessionMutex.withLock {
        if (!isExpectedSessionActive()) {
            return@withLock ExclusiveRestoreResult.SessionChanged
        }
        withContext(NonCancellable) {
            ExclusiveRestoreResult.Executed(restoreBlock())
        }
    }
}
