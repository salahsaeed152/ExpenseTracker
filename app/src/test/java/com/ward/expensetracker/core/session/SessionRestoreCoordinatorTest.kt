package com.ward.expensetracker.core.session

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SessionRestoreCoordinatorTest {

    @Test
    fun `withSessionTransitionLock serializes concurrent transitions`() = runBlocking {
        val coordinator = SessionRestoreCoordinator()
        val firstEntered = CompletableDeferred<Unit>()
        val allowFirstExit = CompletableDeferred<Unit>()
        val secondEntered = CompletableDeferred<Unit>()
        val activeCount = AtomicInteger(0)
        val maxObservedConcurrency = AtomicInteger(0)

        coroutineScope {
            val job1 = launch {
                coordinator.withSessionTransitionLock {
                    val now = activeCount.incrementAndGet()
                    maxObservedConcurrency.accumulateAndGet(now, ::maxOf)
                    firstEntered.complete(Unit)
                    allowFirstExit.await()
                    activeCount.decrementAndGet()
                }
            }

            firstEntered.await()

            val job2 = launch {
                coordinator.withSessionTransitionLock {
                    val now = activeCount.incrementAndGet()
                    maxObservedConcurrency.accumulateAndGet(now, ::maxOf)
                    secondEntered.complete(Unit)
                    activeCount.decrementAndGet()
                }
            }

            assertFalse("Second transition must wait for first lock holder", secondEntered.isCompleted)
            allowFirstExit.complete(Unit)
            secondEntered.await()
            job1.join()
            job2.join()
        }

        assertEquals(1, maxObservedConcurrency.get())
    }

    @Test
    fun `runExclusiveRestore aborts without executing block when session predicate is false`() = runBlocking {
        val coordinator = SessionRestoreCoordinator()
        var executed = false

        val result = coordinator.runExclusiveRestore(
            isExpectedSessionActive = { false },
            restoreBlock = {
                executed = true
                "should-not-run"
            }
        )

        assertEquals(ExclusiveRestoreResult.SessionChanged, result)
        assertFalse(executed)
    }

    @Test
    fun `runExclusiveRestore blocks auth transition while running inside NonCancellable`() = runBlocking {
        val coordinator = SessionRestoreCoordinator()
        val restoreStarted = CompletableDeferred<Unit>()
        val finishRestore = CompletableDeferred<Unit>()
        val transitionStarted = CompletableDeferred<Unit>()
        var restoreCompletedAfterCancel = false

        coroutineScope {
            val restoreJob = launch {
                val result = coordinator.runExclusiveRestore(
                    isExpectedSessionActive = { true },
                    restoreBlock = {
                        restoreStarted.complete(Unit)
                        finishRestore.await()
                        restoreCompletedAfterCancel = true
                        42
                    }
                )
                assertEquals(ExclusiveRestoreResult.Executed(42), result)
            }

            restoreStarted.await()

            val transitionJob = launch {
                coordinator.withSessionTransitionLock {
                    transitionStarted.complete(Unit)
                }
            }

            // Cancelling the outer coroutine must NOT interrupt the NonCancellable restore body.
            restoreJob.cancel()
            assertFalse("Transition must stay blocked while restore runs", transitionStarted.isCompleted)

            finishRestore.complete(Unit)
            restoreJob.join()
            transitionJob.join()
        }

        assertTrue(restoreCompletedAfterCancel)
        assertTrue(transitionStarted.isCompleted)
    }

    @Test
    fun `runExclusiveRestore releases lock after exception so subsequent transitions proceed`() = runBlocking {
        val coordinator = SessionRestoreCoordinator()

        try {
            coordinator.runExclusiveRestore(
                isExpectedSessionActive = { true },
                restoreBlock = { throw IllegalStateException("rollback") }
            )
            fail("Expected IllegalStateException")
        } catch (expected: IllegalStateException) {
            assertEquals("rollback", expected.message)
        }

        val followUp = coordinator.withSessionTransitionLock { "recovered" }
        assertEquals("recovered", followUp)
    }

    @Test
    fun `cancellation while waiting on mutex throws CancellationException and skips restore`() = runBlocking {
        val coordinator = SessionRestoreCoordinator()
        val lockHeld = CompletableDeferred<Unit>()
        val releaseLock = CompletableDeferred<Unit>()
        var restoreExecuted = false

        coroutineScope {
            val holder = launch {
                coordinator.withSessionTransitionLock {
                    lockHeld.complete(Unit)
                    releaseLock.await()
                }
            }

            lockHeld.await()

            val waiter = async {
                coordinator.runExclusiveRestore(
                    isExpectedSessionActive = { true },
                    restoreBlock = {
                        restoreExecuted = true
                        "never"
                    }
                )
            }

            waiter.cancel()
            var cancelled = false
            try {
                waiter.await()
            } catch (_: CancellationException) {
                cancelled = true
            } finally {
                releaseLock.complete(Unit)
                holder.join()
            }

            assertTrue(cancelled)
            assertFalse(restoreExecuted)
        }
    }
}
