package com.ward.expensetracker.feature.accounts.domain.usecase

import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import java.time.Instant
import javax.inject.Inject

class UnarchiveAccountUseCase @Inject constructor(
    private val accountRepository: AccountRepository
) {
    suspend operator fun invoke(id: String, unarchivedAt: Instant) =
        accountRepository.unarchive(id, unarchivedAt)
}
