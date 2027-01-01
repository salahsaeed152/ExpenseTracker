package com.ward.expensetracker.core.dataspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalDataSpaceModelsTest {

    @Test
    fun `guest space maps to dedicated guest database filename`() {
        assertEquals(
            "expense_tracker_guest.db",
            LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Guest)
        )
    }

    @Test
    fun `account database filename is deterministic SHA-256 and never leaks raw UID`() {
        val rawUid = "user-alpha-secret-uid-12345"
        val first = LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Account(rawUid))
        val second = LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Account(rawUid))
        val other = LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Account("user-beta-uid"))

        assertEquals(first, second)
        assertNotEquals(first, other)
        assertTrue(first.startsWith(LocalDataSpaceFileNaming.ACCOUNT_DATABASE_PREFIX))
        assertTrue(first.endsWith(LocalDataSpaceFileNaming.DATABASE_EXTENSION))
        assertFalse(first.contains(rawUid))

        val hash = LocalDataSpaceFileNaming.sha256Hex(rawUid)
        assertEquals(64, hash.length)
        assertEquals(first, LocalDataSpaceFileNaming.accountDatabaseNameForHash(hash))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `blank account UID is rejected`() {
        LocalDataSpaceId.Account("   ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid hash format is rejected`() {
        LocalDataSpaceFileNaming.accountDatabaseNameForHash("not-a-valid-sha256")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `uppercase hex hash is rejected`() {
        val upper = LocalDataSpaceFileNaming.sha256Hex("uid").uppercase()
        LocalDataSpaceFileNaming.accountDatabaseNameForHash(upper)
    }
}
