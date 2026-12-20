package com.ward.expensetracker.feature.transactions.domain.usecase

import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class ObserveTransactionsForAccountUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository
) {
    operator fun invoke(accountId: String): Flow<List<Transaction>> =
        transactionRepository.observeForAccount(accountId)
}
