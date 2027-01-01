package com.ward.expensetracker.core.session

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/**
 * Activity-scoped facade exposing [AppSessionCoordinator] state and gate actions to [MainActivity]
 * without mixing session lifecycle into any account-scoped ViewModelStore.
 */
@HiltViewModel
class AppSessionViewModel @Inject constructor(
    private val coordinator: AppSessionCoordinator
) : ViewModel() {

    val uiState: StateFlow<AppSessionState> = coordinator.uiState

    fun ensureStarted() {
        coordinator.ensureStarted()
    }

    fun retryInitialization() {
        coordinator.retryInitialization()
    }

    fun moveGuestDataToAccount() {
        coordinator.moveGuestDataToAccount()
    }

    fun startFreshAccountSpace() {
        coordinator.startFreshAccountSpace()
    }

    fun signOutFromGate() {
        coordinator.signOutFromGate()
    }

    fun dismissGuestDataNotice() {
        coordinator.dismissGuestDataNotice()
    }
}
