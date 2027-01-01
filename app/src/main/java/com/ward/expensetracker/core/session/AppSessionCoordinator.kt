package com.ward.expensetracker.core.session

import com.ward.expensetracker.core.dataspace.ActiveDataSpace
import com.ward.expensetracker.core.dataspace.DataSpaceError
import com.ward.expensetracker.core.dataspace.GuestDataSummary
import com.ward.expensetracker.core.dataspace.GuestLinkOutcome
import com.ward.expensetracker.core.dataspace.LocalDataSpaceId
import com.ward.expensetracker.core.dataspace.LocalDataSpaceManager
import com.ward.expensetracker.core.dataspace.LocalDataSpaceState
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.CloudAccountUser
import com.ward.expensetracker.feature.auth.domain.repository.AuthRepository
import com.ward.expensetracker.feature.auth.domain.repository.AuthSessionGuard
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class GuestAccountNotice {
    GUEST_DATA_MOVED,
    FRESH_ACCOUNT_GUEST_KEPT,
    EXISTING_ACCOUNT_GUEST_KEPT_SEPARATE
}

sealed interface AppStartupFailure {
    data class MigrationFailed(val error: DataSpaceError) : AppStartupFailure
    data class SpaceOpenFailed(
        val targetId: LocalDataSpaceId,
        val error: DataSpaceError
    ) : AppStartupFailure
    data object SessionVerificationFailed : AppStartupFailure
}

sealed interface AppSessionState {
    data object Loading : AppSessionState

    data class GuestLinkingPrompt(
        val targetUser: CloudAccountUser,
        val guestSummary: GuestDataSummary,
        val inProgress: Boolean = false,
        val error: DataSpaceError? = null
    ) : AppSessionState

    data class Ready(
        val space: ActiveDataSpace,
        val authSession: AuthSessionState,
        val guestAccountNotice: GuestAccountNotice? = null
    ) : AppSessionState

    data class Error(
        val failure: AppStartupFailure,
        val authSession: AuthSessionState,
        val isRetrying: Boolean = false
    ) : AppSessionState
}

/**
 * Coordinates startup initialization, Firebase auth session changes, Guest-to-Account linking
 * decisions, and generation/UID verification before exposing account-scoped UI.
 *
 * Guarantees:
 * - Never exposes financial UI until [LocalDataSpaceManager] reaches [LocalDataSpaceState.Ready]
 *   and matches the current authoritative session.
 * - Immediately invalidates [uiState] to [AppSessionState.Loading] when an identity transition
 *   begins so stale UI/ViewModels cannot display or write to the previous account's database.
 * - Serializes all reconcile, link, and retry operations via [reconcileMutex] with monotonic
 *   [transitionRequestSeq] checks so stale Firebase auth callbacks can never reactivate an
 *   outdated account.
 * - Never silently falls back from a failed account database to Guest or another account.
 */
@Singleton
class AppSessionCoordinator internal constructor(
    private val authRepository: AuthRepository,
    private val authSessionGuard: AuthSessionGuard,
    private val dataSpaceManager: LocalDataSpaceManager,
    private val coordinatorScope: CoroutineScope
) {
    @Inject
    constructor(
        authRepository: AuthRepository,
        authSessionGuard: AuthSessionGuard,
        dataSpaceManager: LocalDataSpaceManager
    ) : this(
        authRepository = authRepository,
        authSessionGuard = authSessionGuard,
        dataSpaceManager = dataSpaceManager,
        coordinatorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    )

    private val started = AtomicBoolean(false)
    private val prepared = AtomicBoolean(false)
    private val reconcileMutex = Mutex()
    private val transitionRequestSeq = AtomicLong(0L)

    // Tracks UIDs where the user explicitly chose "Start with a fresh account" or dismissed linking
    // in this session before the database file was created, preventing duplicate prompts.
    private val freshStartConfirmedUids = HashSet<String>()

    private val _uiState = MutableStateFlow<AppSessionState>(AppSessionState.Loading)
    val uiState: StateFlow<AppSessionState> = _uiState.asStateFlow()

    private var authObserverJob: Job? = null
    private var activeReconcileJob: Job? = null

    fun ensureStarted() {
        if (!started.compareAndSet(false, true)) return
        startObservingAuth()
        enqueueReconciliation(isInteractiveTransition = false)
    }

    fun retryInitialization() {
        val current = _uiState.value
        if (current is AppSessionState.Error) {
            _uiState.value = current.copy(isRetrying = true)
        } else if (current !is AppSessionState.GuestLinkingPrompt) {
            _uiState.value = AppSessionState.Loading
        }
        if (!started.get()) {
            ensureStarted()
        } else {
            enqueueReconciliation(isInteractiveTransition = false)
        }
    }

    fun moveGuestDataToAccount() {
        val prompt = _uiState.value as? AppSessionState.GuestLinkingPrompt ?: return
        val targetUid = prompt.targetUser.uid
        val seqAtAction = transitionRequestSeq.incrementAndGet()
        _uiState.value = prompt.copy(inProgress = true, error = null)

        coordinatorScope.launch {
            reconcileMutex.withLock {
                if (!isRequestCurrentForUid(seqAtAction, targetUid)) {
                    scheduleReconcileLocked(isInteractiveTransition = true)
                    return@withLock
                }

                when (val outcome = dataSpaceManager.linkGuestDataToAccount(targetUid)) {
                    GuestLinkOutcome.LinkedAndGuestReset -> {
                        if (!isRequestCurrentForUid(seqAtAction, targetUid)) {
                            scheduleReconcileLocked(isInteractiveTransition = true)
                            return@withLock
                        }
                        openVerifiedAccountSpaceLocked(
                            expectedUid = targetUid,
                            expectedSeq = seqAtAction,
                            noticeOnReady = GuestAccountNotice.GUEST_DATA_MOVED
                        )
                    }

                    GuestLinkOutcome.TargetAlreadyExists -> {
                        if (!isRequestCurrentForUid(seqAtAction, targetUid)) {
                            scheduleReconcileLocked(isInteractiveTransition = true)
                            return@withLock
                        }
                        openVerifiedAccountSpaceLocked(
                            expectedUid = targetUid,
                            expectedSeq = seqAtAction,
                            noticeOnReady = GuestAccountNotice.EXISTING_ACCOUNT_GUEST_KEPT_SEPARATE
                        )
                    }

                    GuestLinkOutcome.GuestEmptyNoLinkNeeded -> {
                        if (!isRequestCurrentForUid(seqAtAction, targetUid)) {
                            scheduleReconcileLocked(isInteractiveTransition = true)
                            return@withLock
                        }
                        openVerifiedAccountSpaceLocked(
                            expectedUid = targetUid,
                            expectedSeq = seqAtAction,
                            noticeOnReady = null
                        )
                    }

                    is GuestLinkOutcome.Failure -> {
                        if (!isRequestCurrentForUid(seqAtAction, targetUid)) {
                            scheduleReconcileLocked(isInteractiveTransition = true)
                            return@withLock
                        }
                        val refreshedSummary = runCatching {
                            dataSpaceManager.inspectGuestDataSummary()
                        }.getOrDefault(prompt.guestSummary)
                        _uiState.value = AppSessionState.GuestLinkingPrompt(
                            targetUser = prompt.targetUser,
                            guestSummary = refreshedSummary,
                            inProgress = false,
                            error = outcome.error
                        )
                    }
                }
            }
        }
    }

    fun startFreshAccountSpace() {
        val prompt = _uiState.value as? AppSessionState.GuestLinkingPrompt ?: return
        val targetUid = prompt.targetUser.uid
        val seqAtAction = transitionRequestSeq.incrementAndGet()
        _uiState.value = prompt.copy(inProgress = true, error = null)

        coordinatorScope.launch {
            reconcileMutex.withLock {
                if (!isRequestCurrentForUid(seqAtAction, targetUid)) {
                    scheduleReconcileLocked(isInteractiveTransition = true)
                    return@withLock
                }
                freshStartConfirmedUids.add(targetUid)
                val opened = openVerifiedAccountSpaceLocked(
                    expectedUid = targetUid,
                    expectedSeq = seqAtAction,
                    noticeOnReady = GuestAccountNotice.FRESH_ACCOUNT_GUEST_KEPT
                )
                if (opened != null) {
                    // Materialize the new account's database file immediately so subsequent process
                    // restarts detect hasAccountDatabase(uid) == true and never prompt again.
                    runCatching {
                        dataSpaceManager.readInSpace(opened.id, opened.generation) { db ->
                            db.categoryDao().getAll()
                        }
                    }.getOrNull()
                }
            }
        }
    }

    fun signOutFromGate() {
        val seqAtSignOut = transitionRequestSeq.incrementAndGet()
        _uiState.value = AppSessionState.Loading
        coordinatorScope.launch {
            try {
                authRepository.signOut()
            } finally {
                if (transitionRequestSeq.get() == seqAtSignOut || !isCurrentSessionMatchingUi()) {
                    enqueueReconciliation(isInteractiveTransition = true)
                }
            }
        }
    }

    fun dismissGuestDataNotice() {
        val current = _uiState.value
        if (current is AppSessionState.Ready && current.guestAccountNotice != null) {
            _uiState.value = current.copy(guestAccountNotice = null)
        }
    }

    private fun startObservingAuth() {
        authObserverJob?.cancel()
        var lastObservedSpaceId: LocalDataSpaceId? = authRepository.sessionState.value.toTargetSpaceId()
        authObserverJob = coordinatorScope.launch {
            authRepository.sessionState.collect { nextSession ->
                val nextSpaceId = nextSession.toTargetSpaceId()
                val identityChanged = nextSpaceId != lastObservedSpaceId
                lastObservedSpaceId = nextSpaceId

                if (identityChanged) {
                    transitionRequestSeq.incrementAndGet()
                    // Immediately withdraw account-scoped UI before starting async DB switch.
                    invalidateUiIfSpaceMismatched(nextSession, nextSpaceId)
                    enqueueReconciliation(isInteractiveTransition = true)
                } else {
                    // Same UID metadata refresh (e.g., email verified or provider linked) keeps the
                    // current space & Navigation backstack intact, or finishes pending recovery.
                    val current = _uiState.value
                    if (nextSpaceId != null && current is AppSessionState.Ready && current.space.id == nextSpaceId) {
                        _uiState.value = current.copy(authSession = nextSession)
                    } else if (current is AppSessionState.GuestLinkingPrompt &&
                        nextSession is AuthSessionState.Authenticated &&
                        current.targetUser.uid == nextSession.user.uid
                    ) {
                        _uiState.value = current.copy(targetUser = nextSession.user)
                    }
                }
            }
        }
    }

    private fun invalidateUiIfSpaceMismatched(
        nextSession: AuthSessionState,
        nextSpaceId: LocalDataSpaceId?
    ) {
        when (val current = _uiState.value) {
            is AppSessionState.Ready -> {
                if (nextSpaceId == null || current.space.id != nextSpaceId) {
                    _uiState.value = AppSessionState.Loading
                } else {
                    _uiState.value = current.copy(authSession = nextSession)
                }
            }
            is AppSessionState.GuestLinkingPrompt -> {
                if (nextSpaceId == null || LocalDataSpaceId.Account(current.targetUser.uid) != nextSpaceId) {
                    _uiState.value = AppSessionState.Loading
                }
            }
            AppSessionState.Loading,
            is AppSessionState.Error -> Unit
        }
    }

    private fun enqueueReconciliation(isInteractiveTransition: Boolean) {
        activeReconcileJob = coordinatorScope.launch {
            reconcileMutex.withLock {
                scheduleReconcileLocked(isInteractiveTransition = isInteractiveTransition)
            }
        }
    }

    private suspend fun scheduleReconcileLocked(isInteractiveTransition: Boolean) {
        repeat(MAX_RECONCILE_LOOPS) {
            val seq = transitionRequestSeq.get()
            val latestSession = authRepository.sessionState.value
            val desiredSpaceId = latestSession.toTargetSpaceId()

            if (!prepared.get()) {
                val prepError = dataSpaceManager.prepareForStartup()
                if (prepError != null) {
                    _uiState.value = AppSessionState.Error(
                        failure = AppStartupFailure.MigrationFailed(prepError),
                        authSession = authRepository.sessionState.value,
                        isRetrying = false
                    )
                    return
                }
                prepared.set(true)
            }

            // Re-read authoritative session after prepareForStartup() in case auth changed.
            val authoritativeSession = authRepository.sessionState.value
            val authoritativeSpaceId = authoritativeSession.toTargetSpaceId()
            if (authoritativeSpaceId != desiredSpaceId || transitionRequestSeq.get() != seq) {
                return@repeat
            }
            if (authoritativeSpaceId == null) {
                _uiState.value = AppSessionState.Loading
                return
            }

            when (authoritativeSpaceId) {
                LocalDataSpaceId.Guest -> {
                    val result = dataSpaceManager.switchToSpace(LocalDataSpaceId.Guest) {
                        currentAuthoritativeUidOrNull()
                    }
                    if (transitionRequestSeq.get() != seq || currentAuthoritativeUidOrNull() != null) {
                        return@repeat
                    }
                    publishSpaceResultLocked(
                        result = result,
                        authSession = authRepository.sessionState.value,
                        expectedSpaceId = LocalDataSpaceId.Guest,
                        noticeOnReady = null
                    )
                    return
                }

                is LocalDataSpaceId.Account -> {
                    val user = (authoritativeSession as? AuthSessionState.Authenticated)?.user
                        ?: return@repeat
                    val uid = user.uid
                    if (!authSessionGuard.isUidActiveNow(uid)) {
                        if (transitionRequestSeq.get() == seq) {
                            _uiState.value = AppSessionState.Error(
                                failure = AppStartupFailure.SessionVerificationFailed,
                                authSession = authoritativeSession,
                                isRetrying = false
                            )
                            return
                        }
                        return@repeat
                    }

                    val existingPrompt = _uiState.value as? AppSessionState.GuestLinkingPrompt
                    val alreadyHasAccountDb = dataSpaceManager.hasAccountDatabase(uid)

                    if (!alreadyHasAccountDb && uid !in freshStartConfirmedUids) {
                        val guestSummary = dataSpaceManager.inspectGuestDataSummary()
                        if (transitionRequestSeq.get() != seq || currentAuthoritativeUidOrNull() != uid) {
                            return@repeat
                        }
                        if (guestSummary.hasUserAuthoredData) {
                            _uiState.value = AppSessionState.GuestLinkingPrompt(
                                targetUser = user,
                                guestSummary = guestSummary,
                                inProgress = false,
                                error = existingPrompt?.takeIf { it.targetUser.uid == uid }?.error
                            )
                            return
                        }
                    }

                    val notice = if (isInteractiveTransition && alreadyHasAccountDb) {
                        val guestSummary = runCatching {
                            dataSpaceManager.inspectGuestDataSummary()
                        }.getOrNull()
                        if (guestSummary?.hasUserAuthoredData == true) {
                            GuestAccountNotice.EXISTING_ACCOUNT_GUEST_KEPT_SEPARATE
                        } else {
                            null
                        }
                    } else {
                        null
                    }

                    if (transitionRequestSeq.get() != seq || currentAuthoritativeUidOrNull() != uid) {
                        return@repeat
                    }

                    val opened = openVerifiedAccountSpaceLocked(
                        expectedUid = uid,
                        expectedSeq = seq,
                        noticeOnReady = notice
                    )
                    if (opened == null && transitionRequestSeq.get() == seq && currentAuthoritativeUidOrNull() == uid) {
                        return
                    }
                    if (opened != null) {
                        return
                    }
                }
            }
        }
    }

    private suspend fun openVerifiedAccountSpaceLocked(
        expectedUid: String,
        expectedSeq: Long,
        noticeOnReady: GuestAccountNotice?
    ): ActiveDataSpace? {
        val targetId = LocalDataSpaceId.Account(expectedUid)
        val state = dataSpaceManager.switchToSpace(targetId) {
            currentAuthoritativeUidOrNull()
        }
        if (transitionRequestSeq.get() != expectedSeq ||
            currentAuthoritativeUidOrNull() != expectedUid
        ) {
            return null
        }

        if (state is LocalDataSpaceState.Ready && state.space.id == targetId) {
            if (!authSessionGuard.isUidActiveNow(expectedUid)) {
                _uiState.value = AppSessionState.Loading
                return null
            }
        }

        return publishSpaceResultLocked(
            result = state,
            authSession = authRepository.sessionState.value,
            expectedSpaceId = targetId,
            noticeOnReady = noticeOnReady
        )
    }

    private fun publishSpaceResultLocked(
        result: LocalDataSpaceState,
        authSession: AuthSessionState,
        expectedSpaceId: LocalDataSpaceId,
        noticeOnReady: GuestAccountNotice?
    ): ActiveDataSpace? {
        return when (result) {
            is LocalDataSpaceState.Ready -> {
                val active = dataSpaceManager.currentSpaceOrNull()
                if (active == null ||
                    active.id != expectedSpaceId ||
                    active.generation != result.space.generation ||
                    authSession.toTargetSpaceId() != expectedSpaceId
                ) {
                    _uiState.value = AppSessionState.Error(
                        failure = AppStartupFailure.SessionVerificationFailed,
                        authSession = authSession,
                        isRetrying = false
                    )
                    null
                } else {
                    _uiState.value = AppSessionState.Ready(
                        space = active,
                        authSession = authSession,
                        guestAccountNotice = noticeOnReady
                    )
                    active
                }
            }

            is LocalDataSpaceState.MigrationFailed -> {
                _uiState.value = AppSessionState.Error(
                    failure = AppStartupFailure.MigrationFailed(result.error),
                    authSession = authSession,
                    isRetrying = false
                )
                null
            }

            is LocalDataSpaceState.OpenFailed -> {
                _uiState.value = AppSessionState.Error(
                    failure = AppStartupFailure.SpaceOpenFailed(
                        targetId = result.targetId,
                        error = result.error
                    ),
                    authSession = authSession,
                    isRetrying = false
                )
                null
            }

            LocalDataSpaceState.Initializing,
            is LocalDataSpaceState.Transitioning -> {
                _uiState.value = AppSessionState.Loading
                null
            }
        }
    }

    private fun isRequestCurrentForUid(expectedSeq: Long, expectedUid: String): Boolean {
        if (transitionRequestSeq.get() != expectedSeq) return false
        return currentAuthoritativeUidOrNull() == expectedUid &&
            authSessionGuard.isUidActiveNow(expectedUid)
    }

    private fun isCurrentSessionMatchingUi(): Boolean {
        val desiredId = authRepository.sessionState.value.toTargetSpaceId() ?: return false
        return when (val current = _uiState.value) {
            is AppSessionState.Ready -> current.space.id == desiredId
            is AppSessionState.GuestLinkingPrompt ->
                LocalDataSpaceId.Account(current.targetUser.uid) == desiredId
            AppSessionState.Loading,
            is AppSessionState.Error -> false
        }
    }

    private fun currentAuthoritativeUidOrNull(): String? =
        (authRepository.sessionState.value as? AuthSessionState.Authenticated)
            ?.user
            ?.uid
            ?.takeIf { uid -> uid.isNotBlank() && authSessionGuard.isUidActiveNow(uid) }

    private fun AuthSessionState.toTargetSpaceId(): LocalDataSpaceId? = when (this) {
        AuthSessionState.Checking -> null
        is AuthSessionState.Authenticated -> LocalDataSpaceId.Account(user.uid)
        AuthSessionState.LocalOnly,
        is AuthSessionState.Unavailable -> LocalDataSpaceId.Guest
    }

    private companion object {
        const val MAX_RECONCILE_LOOPS = 5
    }
}
