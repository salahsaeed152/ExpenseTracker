package com.ward.expensetracker.feature.transactions.domain.usecase

import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import java.time.Instant
import javax.inject.Inject

class VoidTransactionUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository
) {
    suspend operator fun invoke(id: String, voidedAt: Instant) =
        transactionRepository.void(id, voidedAt)
}
