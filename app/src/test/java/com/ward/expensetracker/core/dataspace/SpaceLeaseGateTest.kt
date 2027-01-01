package com.ward.expensetracker.core.dataspace

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceLeaseGateTest {

    @Test
    fun `allows multiple concurrent leases and tracks active count`() {
        val gate = SpaceLeaseGate()

        assertTrue(gate.tryAcquireLease())
        assertTrue(gate.tryAcquireLease())
        assertTrue(gate.tryAcquireLease())
        assertEquals(3, gate.activeLeaseCount())
        assertFalse(gate.isClosing())

        gate.releaseLease()
        assertEquals(2, gate.activeLeaseCount())
        gate.releaseLease()
        gate.releaseLease()
        assertEquals(0, gate.activeLeaseCount())
    }

    @Test
    fun `markClosing blocks new leases while allowing existing leases to drain`() = runBlocking {
        val gate = SpaceLeaseGate()
        assertTrue(gate.tryAcquireLease())
        assertTrue(gate.tryAcquireLease())

        val drained = gate.markClosing()
        assertTrue(gate.isClosing())
        assertFalse("New leases must be rejected once closing", gate.tryAcquireLease())
        assertFalse(drained.isCompleted)

        gate.releaseLease()
        assertFalse("Must wait for last lease", drained.isCompleted)

        gate.releaseLease()
        assertTrue("Drained signal must complete when active count reaches zero", drained.isCompleted)
    }

    @Test
    fun `awaitDrained suspends until final active lease releases`() = runBlocking {
        val gate = SpaceLeaseGate()
        assertTrue(gate.tryAcquireLease())

        val drainCompleted = CompletableDeferred<Unit>()
        coroutineScope {
            val drainer = launch(start = CoroutineStart.UNDISPATCHED) {
                gate.awaitDrained()
                drainCompleted.complete(Unit)
            }

            assertTrue(gate.isClosing())
            assertFalse(drainCompleted.isCompleted)
            assertFalse(gate.tryAcquireLease())

            gate.releaseLease()
            drainCompleted.await()
            drainer.join()
        }

        assertEquals(0, gate.activeLeaseCount())
    }

    @Test
    fun `double markClosing is idempotent and completes immediately when idle`() = runBlocking {
        val gate = SpaceLeaseGate()
        val first = gate.markClosing()
        val second = gate.markClosing()

        assertTrue(first.isCompleted)
        assertTrue(second.isCompleted)
        assertTrue(gate.isClosing())
        gate.awaitDrained()
        assertFalse(gate.tryAcquireLease())
    }
}
