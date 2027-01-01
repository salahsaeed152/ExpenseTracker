package com.ward.expensetracker.feature.auth.domain.repository

/**
 * Narrow read-only check verifying whether a Firebase UID is still the active authenticated
 * session right now. Kept separate from [AuthRepository] so Phase 1 callers and fakes remain
 * unchanged.
 */
fun interface AuthSessionGuard {
    fun isUidActiveNow(expectedUid: String): Boolean
}
