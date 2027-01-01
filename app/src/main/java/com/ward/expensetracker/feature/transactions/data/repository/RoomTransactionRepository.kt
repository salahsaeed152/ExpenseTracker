package com.ward.expensetracker.feature.transactions.data.repository

import androidx.room3.withWriteTransaction
import com.ward.expensetracker.core.dataspace.LocalDataSpaceManager
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.accounts.data.local.AccountDao
import com.ward.expensetracker.feature.accounts.data.local.toDomain as accountToDomain
import com.ward.expensetracker.feature.categories.data.local.CategoryDao
import com.ward.expensetracker.feature.categories.data.local.toDomain as categoryToDomain
import com.ward.expensetracker.feature.transactions.data.local.TransactionDao
import com.ward.expensetracker.feature.transactions.data.local.toDomain
import com.ward.expensetracker.feature.transactions.data.local.toEntity
import com.ward.expensetracker.feature.transactions.domain.repository.*
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomTransactionRepository @Inject constructor(
    private val dataSpaceManager: LocalDataSpaceManager
) : TransactionRepository {

    override fun observeAll(): Flow<List<Transaction>> =
        dataSpaceManager.observeInActiveSpace { db ->
            db.transactionDao().observeAll().map { rows -> rows.map { it.toDomain() } }
        }

    override fun observeForAccount(accountId: String): Flow<List<Transaction>> =
        dataSpaceManager.observeInActiveSpace { db ->
            db.transactionDao().observeForAccount(accountId).map { rows -> rows.map { it.toDomain() } }
        }

    override suspend fun getById(id: String): Transaction? =
        dataSpaceManager.readInCurrentSpace { db ->
            db.transactionDao().findById(id)?.toDomain()
        }

    override suspend fun create(transaction: Transaction) {
        dataSpaceManager.writeInCurrentSpace { db ->
            db.withWriteTransaction {
                val accountDao = db.accountDao()
                val categoryDao = db.categoryDao()
                val transactionDao = db.transactionDao()

                if (transactionDao.findById(transaction.id) != null) {
                    throw TransactionAlreadyExistsException(transaction.id)
                }

                when (transaction) {
                    is IncomeTransaction -> {
                        validateAccount(
                            accountDao,
                            transaction.destinationAccountId,
                            transaction.amount.currency.code
                        )
                        transaction.categoryId?.let {
                            validateCategory(categoryDao, it, CategoryType.INCOME)
                        }
                    }

                    is ExpenseTransaction -> {
                        transaction.transferFeeForId?.let { transferId ->
                            validateTransferFee(transactionDao, transaction, transferId)
                        }
                        validateAccount(
                            accountDao,
                            transaction.sourceAccountId,
                            transaction.amount.currency.code
                        )
                        validateCategory(categoryDao, transaction.categoryId, CategoryType.EXPENSE)
                    }

                    is TransferTransaction -> {
                        validateAccount(
                            accountDao,
                            transaction.sourceAccountId,
                            transaction.sentAmount.currency.code
                        )
                        validateAccount(
                            accountDao,
                            transaction.destinationAccountId,
                            transaction.receivedAmount.currency.code
                        )
                    }
                }

                transactionDao.insert(transaction.toEntity())
            }
        }
    }

    override suspend fun createTransferWithFee(
        transfer: TransferTransaction,
        fee: ExpenseTransaction?
    ) {
        dataSpaceManager.writeInCurrentSpace { db ->
            db.withWriteTransaction {
                val accountDao = db.accountDao()
                val categoryDao = db.categoryDao()
                val transactionDao = db.transactionDao()

                if (transactionDao.findById(transfer.id) != null) {
                    throw TransactionAlreadyExistsException(transfer.id)
                }
                validateAccount(accountDao, transfer.sourceAccountId, transfer.sentAmount.currency.code)
                validateAccount(
                    accountDao,
                    transfer.destinationAccountId,
                    transfer.receivedAmount.currency.code
                )
                transactionDao.insert(transfer.toEntity())

                if (fee != null) {
                    if (transactionDao.findById(fee.id) != null) {
                        throw TransactionAlreadyExistsException(fee.id)
                    }
                    if (fee.transferFeeForId != transfer.id) {
                        throw TransferFeeParentMismatchException(transfer.id)
                    }
                    validateTransferFee(transactionDao, fee, transfer.id)
                    validateAccount(accountDao, fee.sourceAccountId, fee.amount.currency.code)
                    validateCategory(categoryDao, fee.categoryId, CategoryType.EXPENSE)
                    transactionDao.insert(fee.toEntity())
                }
            }
        }
    }

    override suspend fun void(id: String, voidedAt: Instant) {
        dataSpaceManager.writeInCurrentSpace { db ->
            db.withWriteTransaction {
                val transactionDao = db.transactionDao()
                val row = transactionDao.findById(id) ?: throw TransactionNotFoundException(id)
                val transaction = row.toDomain()
                if (transaction.voidedAt != null) throw TransactionAlreadyVoidedException(id)
                if (voidedAt.isBefore(transaction.createdAt)) {
                    throw InvalidVoidTimestampException(id, voidedAt)
                }

                val changed = transactionDao.voidTransaction(id, voidedAt.toEpochMilli())
                if (changed != 1) {
                    // The write transaction prevents another writer from changing this row between
                    // lookup and update. Treat an unexpected row count as a persistence failure.
                    error("Voiding transaction '$id' affected $changed rows after validation")
                }
            }
        }
    }

    private suspend fun validateAccount(
        accountDao: AccountDao,
        accountId: String,
        currencyCode: String
    ) {
        val row = accountDao.findById(accountId) ?: throw ReferencedAccountNotFoundException(accountId)
        val account = row.accountToDomain()
        if (account.archivedAt != null) throw ReferencedAccountArchivedException(accountId)
        if (account.currency.code != currencyCode) {
            throw TransactionAccountCurrencyMismatchException(accountId)
        }
    }

    private suspend fun validateCategory(
        categoryDao: CategoryDao,
        categoryId: String,
        expectedType: CategoryType
    ) {
        val row = categoryDao.findById(categoryId)
            ?: throw ReferencedCategoryNotFoundException(categoryId)
        val category = row.categoryToDomain()
        if (category.archivedAt != null) throw ReferencedCategoryArchivedException(categoryId)
        if (category.type != expectedType) {
            throw TransactionCategoryTypeMismatchException(categoryId)
        }
    }

    private suspend fun validateTransferFee(
        transactionDao: TransactionDao,
        fee: ExpenseTransaction,
        transferId: String
    ) {
        val parentRow = transactionDao.findById(transferId)
            ?: throw TransferFeeParentNotFoundException(transferId)
        val parent = parentRow.toDomain()
        val transfer = parent as? TransferTransaction
            ?: throw TransferFeeParentIsNotTransferException(transferId)
        if (transfer.voidedAt != null) throw TransferFeeParentVoidedException(transferId)
        if (fee.sourceAccountId != transfer.sourceAccountId) {
            throw TransferFeeSourceAccountMismatchException(transferId)
        }
        if (fee.amount.currency != transfer.sentAmount.currency) {
            throw TransferFeeCurrencyMismatchException(transferId)
        }
        if (transactionDao.findTransferFeeForId(transferId) != null) {
            throw TransferFeeAlreadyExistsException(transferId)
        }
    }
}
