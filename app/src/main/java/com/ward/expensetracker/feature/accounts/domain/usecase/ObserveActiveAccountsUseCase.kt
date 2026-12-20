package com.ward.expensetracker.feature.accounts.domain.usecase

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class ObserveActiveAccountsUseCase @Inject constructor(
    private val accountRepository: AccountRepository
) {
    operator fun invoke(): Flow<List<Account>> = accountRepository.observeActive()
}
