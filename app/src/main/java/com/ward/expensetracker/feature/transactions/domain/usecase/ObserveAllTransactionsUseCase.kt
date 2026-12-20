package com.ward.expensetracker.feature.transactions.domain.usecase

import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class ObserveAllTransactionsUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository
) {
    operator fun invoke(): Flow<List<Transaction>> = transactionRepository.observeAll()
}
