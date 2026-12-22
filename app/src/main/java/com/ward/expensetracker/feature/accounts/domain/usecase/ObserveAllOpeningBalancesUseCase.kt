package com.ward.expensetracker.feature.accounts.domain.usecase

import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class ObserveAllOpeningBalancesUseCase @Inject constructor(
    private val openingBalanceRepository: OpeningBalanceRepository
) {
    operator fun invoke(): Flow<List<OpeningBalance>> = openingBalanceRepository.observeAll()
}
