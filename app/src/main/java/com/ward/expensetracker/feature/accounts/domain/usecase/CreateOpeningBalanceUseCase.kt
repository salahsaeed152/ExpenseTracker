package com.ward.expensetracker.feature.accounts.domain.usecase

import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceRepository
import javax.inject.Inject

class CreateOpeningBalanceUseCase @Inject constructor(
    private val openingBalanceRepository: OpeningBalanceRepository
) {
    suspend operator fun invoke(openingBalance: OpeningBalance) =
        openingBalanceRepository.create(openingBalance)
}
