package com.ward.expensetracker.feature.accounts.domain.usecase

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import javax.inject.Inject

class GetAccountByIdUseCase @Inject constructor(
    private val accountRepository: AccountRepository
) {
    suspend operator fun invoke(id: String): Account? = accountRepository.getById(id)
}
