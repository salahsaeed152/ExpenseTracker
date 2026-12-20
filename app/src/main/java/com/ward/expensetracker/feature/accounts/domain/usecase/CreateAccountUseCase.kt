package com.ward.expensetracker.feature.accounts.domain.usecase

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import javax.inject.Inject

class CreateAccountUseCase @Inject constructor(
    private val accountRepository: AccountRepository
) {
    suspend operator fun invoke(account: Account) = accountRepository.create(account)
}
