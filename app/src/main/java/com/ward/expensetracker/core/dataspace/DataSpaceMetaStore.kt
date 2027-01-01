package com.ward.expensetracker.core.dataspace

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first

private const val DATA_SPACE_META_STORE_NAME = "data_space_meta"

private val Context.dataSpaceMetaDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DATA_SPACE_META_STORE_NAME
)

/**
 * Persistence contract for migration completion flags and the crash-safe Guest-to-Account link
 * journal. Intentionally isolated from `app_preferences` (theme, language, default currency).
 */
interface DataSpaceMetaStore {
    suspend fun isLegacyDbMigrated(): Boolean
    suspend fun setLegacyDbMigrated(migrated: Boolean)
    suspend fun readGuestLinkJournal(): GuestLinkJournal
    suspend fun writeGuestLinkJournal(journal: GuestLinkJournal)
    suspend fun clearGuestLinkJournal()
}

@Singleton
class DataStoreDataSpaceMetaStore internal constructor(
    private val dataStore: DataStore<Preferences>
) : DataSpaceMetaStore {

    @Inject
    constructor(@ApplicationContext context: Context) : this(context.dataSpaceMetaDataStore)

    override suspend fun isLegacyDbMigrated(): Boolean =
        safeRead()[Keys.LEGACY_DB_MIGRATED_V1] ?: false

    override suspend fun setLegacyDbMigrated(migrated: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.LEGACY_DB_MIGRATED_V1] = migrated
        }
    }

    override suspend fun readGuestLinkJournal(): GuestLinkJournal {
        val prefs = safeRead()
        val phaseName = prefs[Keys.LINK_PHASE]
        val phase = phaseName
            ?.let { raw -> GuestLinkPhase.entries.firstOrNull { it.name == raw } }
            ?: GuestLinkPhase.NONE
        if (phase == GuestLinkPhase.NONE) {
            return GuestLinkJournal(phase = GuestLinkPhase.NONE)
        }
        val counts = readExpectedCounts(prefs)
        return GuestLinkJournal(
            phase = phase,
            targetUidHash = prefs[Keys.LINK_TARGET_UID_HASH],
            expectedCounts = counts,
            startedAtEpochMs = prefs[Keys.LINK_STARTED_AT_EPOCH_MS]
        )
    }

    override suspend fun writeGuestLinkJournal(journal: GuestLinkJournal) {
        dataStore.edit { prefs ->
            prefs[Keys.LINK_PHASE] = journal.phase.name
            val uidHash = journal.targetUidHash
            if (uidHash != null) {
                prefs[Keys.LINK_TARGET_UID_HASH] = uidHash
            } else {
                prefs.remove(Keys.LINK_TARGET_UID_HASH)
            }
            val startedAt = journal.startedAtEpochMs
            if (startedAt != null) {
                prefs[Keys.LINK_STARTED_AT_EPOCH_MS] = startedAt
            } else {
                prefs.remove(Keys.LINK_STARTED_AT_EPOCH_MS)
            }
            val counts = journal.expectedCounts
            if (counts != null) {
                prefs[Keys.LINK_COUNT_ACCOUNTS] = counts.accounts
                prefs[Keys.LINK_COUNT_CATEGORIES] = counts.categories
                prefs[Keys.LINK_COUNT_OPENING_BALANCES] = counts.openingBalances
                prefs[Keys.LINK_COUNT_TRANSACTIONS] = counts.transactions
                prefs[Keys.LINK_COUNT_MARKERS] = counts.initializationMarkers
            } else {
                removeCountKeys(prefs)
            }
        }
    }

    override suspend fun clearGuestLinkJournal() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.LINK_PHASE)
            prefs.remove(Keys.LINK_TARGET_UID_HASH)
            prefs.remove(Keys.LINK_STARTED_AT_EPOCH_MS)
            removeCountKeys(prefs)
        }
    }

    private suspend fun safeRead(): Preferences = dataStore.data
        .catch { failure ->
            if (failure is IOException) {
                emit(emptyPreferences())
            } else {
                throw failure
            }
        }
        .first()

    private fun readExpectedCounts(prefs: Preferences): DataSpaceRecordCounts? {
        val accounts = prefs[Keys.LINK_COUNT_ACCOUNTS] ?: return null
        val categories = prefs[Keys.LINK_COUNT_CATEGORIES] ?: return null
        val openingBalances = prefs[Keys.LINK_COUNT_OPENING_BALANCES] ?: return null
        val transactions = prefs[Keys.LINK_COUNT_TRANSACTIONS] ?: return null
        val markers = prefs[Keys.LINK_COUNT_MARKERS] ?: return null
        return DataSpaceRecordCounts(
            accounts = accounts,
            categories = categories,
            openingBalances = openingBalances,
            transactions = transactions,
            initializationMarkers = markers
        )
    }

    private fun removeCountKeys(prefs: androidx.datastore.preferences.core.MutablePreferences) {
        prefs.remove(Keys.LINK_COUNT_ACCOUNTS)
        prefs.remove(Keys.LINK_COUNT_CATEGORIES)
        prefs.remove(Keys.LINK_COUNT_OPENING_BALANCES)
        prefs.remove(Keys.LINK_COUNT_TRANSACTIONS)
        prefs.remove(Keys.LINK_COUNT_MARKERS)
    }

    private object Keys {
        val LEGACY_DB_MIGRATED_V1 = booleanPreferencesKey("legacy_db_migrated_v1")
        val LINK_PHASE = stringPreferencesKey("guest_link_phase")
        val LINK_TARGET_UID_HASH = stringPreferencesKey("guest_link_target_uid_hash")
        val LINK_STARTED_AT_EPOCH_MS = longPreferencesKey("guest_link_started_at_epoch_ms")
        val LINK_COUNT_ACCOUNTS = intPreferencesKey("guest_link_count_accounts")
        val LINK_COUNT_CATEGORIES = intPreferencesKey("guest_link_count_categories")
        val LINK_COUNT_OPENING_BALANCES = intPreferencesKey("guest_link_count_opening_balances")
        val LINK_COUNT_TRANSACTIONS = intPreferencesKey("guest_link_count_transactions")
        val LINK_COUNT_MARKERS = intPreferencesKey("guest_link_count_markers")
    }
}
