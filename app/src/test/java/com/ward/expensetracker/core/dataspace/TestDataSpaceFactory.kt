package com.ward.expensetracker.core.dataspace

import android.content.Context
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.session.SessionRestoreCoordinator
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment

/**
 * Shared test helper that wraps a single Room [ExpenseTrackerDatabase] inside a real
 * [LocalDataSpaceManager] without touching disk-based legacy migration files.
 */
internal object TestDataSpaceFactory {
    fun forDatabase(
        database: ExpenseTrackerDatabase,
        context: Context = RuntimeEnvironment.getApplication(),
        spaceId: LocalDataSpaceId = LocalDataSpaceId.Guest
    ): LocalDataSpaceManager {
        val metaStore = InMemoryDataSpaceMetaStore()
        val manager = LocalDataSpaceManager(
            context = context,
            metaStore = metaStore,
            legacyDatabaseMigrator = LegacyDatabaseMigrator(context, metaStore),
            sessionRestoreCoordinator = SessionRestoreCoordinator(),
            databaseOpener = { database }
        )
        runBlocking {
            val uid = (spaceId as? LocalDataSpaceId.Account)?.uid
            val state = manager.switchToSpace(spaceId) { uid }
            check(state is LocalDataSpaceState.Ready) {
                "Expected Ready test data space, got $state"
            }
        }
        return manager
    }

    fun spaceForUiTest(
        database: ExpenseTrackerDatabase,
        spaceId: LocalDataSpaceId,
        generation: Long
    ): ActiveDataSpace = ActiveDataSpace(
        id = spaceId,
        generation = generation,
        databaseName = LocalDataSpaceFileNaming.databaseNameFor(spaceId),
        database = database,
        leaseGate = SpaceLeaseGate()
    )
}
