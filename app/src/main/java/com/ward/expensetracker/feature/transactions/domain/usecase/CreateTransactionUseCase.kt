package com.ward.expensetracker.feature.transactions.domain.usecase

import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import javax.inject.Inject

class CreateTransactionUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository
) {
    suspend operator fun invoke(transaction: Transaction) = transactionRepository.create(transaction)
}
