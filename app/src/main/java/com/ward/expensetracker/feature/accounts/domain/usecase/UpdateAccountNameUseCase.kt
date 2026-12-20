package com.ward.expensetracker.feature.accounts.domain.usecase

import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import java.time.Instant
import javax.inject.Inject

class UpdateAccountNameUseCase @Inject constructor(
    private val accountRepository: AccountRepository
) {
    suspend operator fun invoke(id: String, name: String, updatedAt: Instant) =
        accountRepository.updateName(id, name, updatedAt)
}
