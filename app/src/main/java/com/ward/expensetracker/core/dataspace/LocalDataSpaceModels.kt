package com.ward.expensetracker.core.dataspace

import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import java.security.MessageDigest

/** Logical local persistence boundary isolating Guest and per-Firebase-UID Room databases. */
sealed interface LocalDataSpaceId {
    data object Guest : LocalDataSpaceId
    data class Account(val uid: String) : LocalDataSpaceId {
        init {
            require(uid.isNotBlank()) { "Account UID must not be blank" }
        }
    }
}

/** Deterministic, filesystem-safe SQLite filename mapping that never leaks raw Firebase UIDs. */
object LocalDataSpaceFileNaming {
    const val GUEST_DATABASE_NAME = "expense_tracker_guest.db"
    const val ACCOUNT_DATABASE_PREFIX = "expense_tracker_u_"
    const val DATABASE_EXTENSION = ".db"
    const val MIGRATING_SUFFIX = ".migrating"
    const val LINKING_TMP_SUFFIX = ".linking.tmp"

    val SQLITE_SIDECAR_SUFFIXES: List<String> = listOf("-wal", "-shm", "-journal")

    fun databaseNameFor(spaceId: LocalDataSpaceId): String = when (spaceId) {
        LocalDataSpaceId.Guest -> GUEST_DATABASE_NAME
        is LocalDataSpaceId.Account ->
            "$ACCOUNT_DATABASE_PREFIX${sha256Hex(spaceId.uid)}$DATABASE_EXTENSION"
    }

    fun accountDatabaseNameForHash(uidHash: String): String {
        require(SHA256_HEX_REGEX.matches(uidHash)) { "Invalid UID hash format" }
        return "$ACCOUNT_DATABASE_PREFIX$uidHash$DATABASE_EXTENSION"
    }

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (byte in digest) {
                val intValue = byte.toInt() and 0xFF
                append(HEX_CHARS[intValue ushr 4])
                append(HEX_CHARS[intValue and 0x0F])
            }
        }
    }

    private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
    private const val HEX_CHARS = "0123456789abcdef"
}

/** Exact row counts across the five Room v5 tables. */
data class DataSpaceRecordCounts(
    val accounts: Int,
    val categories: Int,
    val openingBalances: Int,
    val transactions: Int,
    val initializationMarkers: Int
)

/** Summary describing whether the Guest database contains user-authored financial data. */
data class GuestDataSummary(
    val counts: DataSpaceRecordCounts,
    val hasUserAuthoredData: Boolean
)

/** Durable phase for crash-safe Guest-to-Account linking (persisted in `data_space_meta`). */
enum class GuestLinkPhase {
    NONE,
    SNAPSHOT_PENDING,
    COPYING,
    VERIFYING,
    RENAMED,
    TARGET_COMMITTED,
    RESETTING_GUEST
}

data class GuestLinkJournal(
    val phase: GuestLinkPhase = GuestLinkPhase.NONE,
    val targetUidHash: String? = null,
    val expectedCounts: DataSpaceRecordCounts? = null,
    val startedAtEpochMs: Long? = null
)

/**
 * Active generation-stamped Room database handle owned exclusively by [LocalDataSpaceManager].
 * Callers must never store [database] or derived DAOs beyond a single leased operation.
 */
class ActiveDataSpace internal constructor(
    val id: LocalDataSpaceId,
    val generation: Long,
    val databaseName: String,
    internal val database: ExpenseTrackerDatabase,
    internal val leaseGate: SpaceLeaseGate
)

sealed interface DataSpaceError {
    data object CheckpointFailed : DataSpaceError
    data object CopyFailed : DataSpaceError
    data object InsufficientStorage : DataSpaceError
    data object VerificationFailed : DataSpaceError
    data object MigrationFailed : DataSpaceError
    data object DatabaseOpenFailed : DataSpaceError
    data object TargetAlreadyExists : DataSpaceError
    data object Unexpected : DataSpaceError
}

sealed interface LocalDataSpaceState {
    data object Initializing : LocalDataSpaceState
    data class Ready(val space: ActiveDataSpace) : LocalDataSpaceState
    data class Transitioning(val targetId: LocalDataSpaceId) : LocalDataSpaceState
    data class MigrationFailed(val error: DataSpaceError) : LocalDataSpaceState
    data class OpenFailed(
        val targetId: LocalDataSpaceId,
        val error: DataSpaceError
    ) : LocalDataSpaceState
}

sealed interface GuestLinkOutcome {
    data object LinkedAndGuestReset : GuestLinkOutcome
    data object TargetAlreadyExists : GuestLinkOutcome
    data object GuestEmptyNoLinkNeeded : GuestLinkOutcome
    data class Failure(val error: DataSpaceError) : GuestLinkOutcome
}

class DataSpaceChangedException :
    RuntimeException("Active local data space changed before operation completed")

class DataSpaceNotReadyException(
    val state: LocalDataSpaceState
) : RuntimeException("Local data space is not ready: ${state::class.simpleName}")

class DataSpaceUnauthorizedException(
    message: String = "Operation is not authorized for the active local data space"
) : RuntimeException(message)

class DataSpaceOperationFailedException(
    val error: DataSpaceError,
    cause: Throwable? = null
) : RuntimeException("Local data space operation failed: ${error::class.simpleName}", cause)
