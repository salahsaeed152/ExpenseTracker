package com.ward.expensetracker.feature.transactions.domain.usecase

import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import javax.inject.Inject

class CreateTransferWithFeeUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository
) {
    suspend operator fun invoke(
        transfer: TransferTransaction,
        fee: ExpenseTransaction?
    ) = transactionRepository.createTransferWithFee(transfer, fee)
}
