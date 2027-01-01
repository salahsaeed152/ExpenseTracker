package com.ward.expensetracker.feature.settings.presentation.viewmodel

import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ward.expensetracker.feature.settings.data.locale.AppLanguageController
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LanguageSwitchPhase {
    IDLE,
    ENTERING_OVERLAY,
    AWAITING_TARGET_DRAW
}

data class LanguageSwitchUiState(
    val phase: LanguageSwitchPhase = LanguageSwitchPhase.IDLE,
    val targetLanguage: AppLanguage? = null,
    val attemptId: Long = 0L,
    val hasDispatchedLocale: Boolean = false,
    val error: SettingsSaveError? = null
) {
    val isSwitching: Boolean get() = phase != LanguageSwitchPhase.IDLE
}

fun AppLanguage.expectedLayoutDirection(): LayoutDirection = when (this) {
    AppLanguage.ARABIC -> LayoutDirection.Rtl
    AppLanguage.ENGLISH -> LayoutDirection.Ltr
}

/**
 * Activity-scoped coordinator for language switching, backed by [SavedStateHandle] so transient
 * switch state survives unexpected Activity recreation without duplicating [setLanguage] calls.
 */
@HiltViewModel
class LanguageSwitchViewModel @Inject constructor(
    private val appLanguageController: AppLanguageController,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val stateLock = Any()
    private val _uiState = MutableStateFlow(restoreState())
    val uiState: StateFlow<LanguageSwitchUiState> = _uiState.asStateFlow()

    private var recoveryTimeoutJob: Job? = null

    init {
        if (_uiState.value.phase == LanguageSwitchPhase.AWAITING_TARGET_DRAW) {
            scheduleRecoveryTimeout(_uiState.value.attemptId)
        }
    }

    fun requestLanguageSwitch(targetLanguage: AppLanguage) {
        synchronized(stateLock) {
            if (_uiState.value.isSwitching) return
            val currentActive = try {
                appLanguageController.getActiveLanguage()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            if (currentActive == targetLanguage) {
                if (_uiState.value.error != null) {
                    _uiState.update { it.copy(error = null) }
                }
                return
            }

            val nextAttemptId = _uiState.value.attemptId + 1L
            updateAndPersistState(
                phase = LanguageSwitchPhase.ENTERING_OVERLAY,
                targetLanguage = targetLanguage,
                attemptId = nextAttemptId,
                hasDispatchedLocale = false,
                error = null
            )
        }
    }

    fun onOverlayEntered(attemptId: Long) {
        val targetLanguage: AppLanguage = synchronized(stateLock) {
            val current = _uiState.value
            if (current.phase != LanguageSwitchPhase.ENTERING_OVERLAY ||
                current.attemptId != attemptId ||
                current.hasDispatchedLocale ||
                current.targetLanguage == null
            ) {
                return
            }

            // Persist dispatch state BEFORE calling setLanguage so even an immediate
            // Activity recreation cannot invoke setLanguage a second time.
            updateAndPersistState(
                phase = LanguageSwitchPhase.AWAITING_TARGET_DRAW,
                targetLanguage = current.targetLanguage,
                attemptId = current.attemptId,
                hasDispatchedLocale = true,
                error = null
            )
            current.targetLanguage
        }

        scheduleRecoveryTimeout(attemptId)

        try {
            appLanguageController.setLanguage(targetLanguage)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            synchronized(stateLock) {
                if (_uiState.value.attemptId == attemptId) {
                    recoveryTimeoutJob?.cancel()
                    recoveryTimeoutJob = null
                    updateAndPersistState(
                        phase = LanguageSwitchPhase.IDLE,
                        targetLanguage = null,
                        attemptId = attemptId,
                        hasDispatchedLocale = false,
                        error = SettingsSaveError.LanguageUpdateFailed
                    )
                }
            }
        }
    }

    fun onTargetUiDrawn(
        attemptId: Long,
        renderedLanguage: AppLanguage,
        layoutDirection: LayoutDirection
    ) {
        synchronized(stateLock) {
            val current = _uiState.value
            if (current.phase != LanguageSwitchPhase.AWAITING_TARGET_DRAW ||
                current.attemptId != attemptId ||
                !current.hasDispatchedLocale ||
                current.targetLanguage != renderedLanguage ||
                layoutDirection != renderedLanguage.expectedLayoutDirection()
            ) {
                return
            }

            recoveryTimeoutJob?.cancel()
            recoveryTimeoutJob = null
            updateAndPersistState(
                phase = LanguageSwitchPhase.IDLE,
                targetLanguage = null,
                attemptId = attemptId,
                hasDispatchedLocale = false,
                error = null
            )
        }
    }

    fun consumeError() {
        _uiState.update { it.copy(error = null) }
    }

    override fun onCleared() {
        recoveryTimeoutJob?.cancel()
        recoveryTimeoutJob = null
        super.onCleared()
    }

    private fun scheduleRecoveryTimeout(attemptId: Long) {
        recoveryTimeoutJob?.cancel()
        recoveryTimeoutJob = viewModelScope.launch {
            delay(RECOVERY_TIMEOUT_MS)
            synchronized(stateLock) {
                val current = _uiState.value
                if (current.phase == LanguageSwitchPhase.AWAITING_TARGET_DRAW &&
                    current.attemptId == attemptId
                ) {
                    updateAndPersistState(
                        phase = LanguageSwitchPhase.IDLE,
                        targetLanguage = null,
                        attemptId = attemptId,
                        hasDispatchedLocale = false,
                        error = null
                    )
                }
            }
        }
    }

    private fun restoreState(): LanguageSwitchUiState {
        val rawPhase = savedStateHandle.get<String>(KEY_PHASE)
        val restoredPhase = rawPhase?.let { name ->
            LanguageSwitchPhase.entries.firstOrNull { it.name == name }
        } ?: LanguageSwitchPhase.IDLE
        val rawTag = savedStateHandle.get<String>(KEY_TARGET_LANGUAGE_TAG)
        val restoredTarget = rawTag?.let(AppLanguage::fromLanguageTag)
        val restoredAttemptId = savedStateHandle.get<Long>(KEY_ATTEMPT_ID) ?: 0L
        val restoredDispatched = savedStateHandle.get<Boolean>(KEY_HAS_DISPATCHED_LOCALE) ?: false

        val normalizedPhase = when {
            restoredTarget == null -> LanguageSwitchPhase.IDLE
            restoredPhase == LanguageSwitchPhase.ENTERING_OVERLAY && restoredDispatched ->
                LanguageSwitchPhase.AWAITING_TARGET_DRAW
            else -> restoredPhase
        }

        return LanguageSwitchUiState(
            phase = normalizedPhase,
            targetLanguage = if (normalizedPhase == LanguageSwitchPhase.IDLE) null else restoredTarget,
            attemptId = restoredAttemptId,
            hasDispatchedLocale = normalizedPhase == LanguageSwitchPhase.AWAITING_TARGET_DRAW && restoredDispatched
        )
    }

    private fun updateAndPersistState(
        phase: LanguageSwitchPhase,
        targetLanguage: AppLanguage?,
        attemptId: Long,
        hasDispatchedLocale: Boolean,
        error: SettingsSaveError?
    ) {
        savedStateHandle[KEY_PHASE] = phase.name
        savedStateHandle[KEY_TARGET_LANGUAGE_TAG] = targetLanguage?.languageTag
        savedStateHandle[KEY_ATTEMPT_ID] = attemptId
        savedStateHandle[KEY_HAS_DISPATCHED_LOCALE] = hasDispatchedLocale
        _uiState.value = LanguageSwitchUiState(
            phase = phase,
            targetLanguage = targetLanguage,
            attemptId = attemptId,
            hasDispatchedLocale = hasDispatchedLocale,
            error = error
        )
    }

    internal companion object {
        const val KEY_PHASE = "language_switch_phase"
        const val KEY_TARGET_LANGUAGE_TAG = "language_switch_target_tag"
        const val KEY_ATTEMPT_ID = "language_switch_attempt_id"
        const val KEY_HAS_DISPATCHED_LOCALE = "language_switch_dispatched"
        const val RECOVERY_TIMEOUT_MS = 4000L
    }
}
