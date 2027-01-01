package com.ward.expensetracker.core.dataspace

import kotlinx.coroutines.CompletableDeferred

/**
 * Ref-counted lease gate attached to a single [ActiveDataSpace] generation.
 *
 * Allows multiple concurrent reads/writes inside the active space without holding a global mutex,
 * while guaranteeing that [LocalDataSpaceManager] never closes the underlying Room database until
 * every active lease (including reactive Flow collectors and write transactions) has drained.
 */
class SpaceLeaseGate {
    private val lock = Any()
    private var closing = false
    private var activeLeases = 0
    private var drainedSignal: CompletableDeferred<Unit>? = null

    fun isClosing(): Boolean = synchronized(lock) { closing }

    fun activeLeaseCount(): Int = synchronized(lock) { activeLeases }

    /**
     * Atomically acquires a lease if this gate has not started closing.
     * Returns `false` if closing has started; callers must not touch the database in that case.
     */
    fun tryAcquireLease(): Boolean = synchronized(lock) {
        if (closing) {
            false
        } else {
            activeLeases++
            true
        }
    }

    /** Releases a previously acquired lease and wakes [awaitDrained] once active count hits zero. */
    fun releaseLease() {
        val toComplete = synchronized(lock) {
            check(activeLeases > 0) { "releaseLease() called with no active leases" }
            activeLeases--
            if (closing && activeLeases == 0) {
                drainedSignal.also { drainedSignal = null }
            } else {
                null
            }
        }
        toComplete?.complete(Unit)
    }

    /**
     * Marks this gate as closing (rejecting all future [tryAcquireLease] calls) and returns a
     * deferred that completes once [activeLeases] reaches zero. Safe to call multiple times.
     */
    fun markClosing(): CompletableDeferred<Unit> = synchronized(lock) {
        closing = true
        if (activeLeases == 0) {
            CompletableDeferred(Unit)
        } else {
            drainedSignal ?: CompletableDeferred<Unit>().also { drainedSignal = it }
        }
    }

    /** Marks the gate closing and suspends until all currently held leases are released. */
    suspend fun awaitDrained() {
        markClosing().await()
    }
}
