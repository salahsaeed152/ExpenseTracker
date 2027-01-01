package com.ward.expensetracker.feature.accounts.data.repository

import androidx.room3.withWriteTransaction
import com.ward.expensetracker.core.dataspace.LocalDataSpaceManager
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.feature.accounts.data.local.toDomain
import com.ward.expensetracker.feature.accounts.data.local.toEntity
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAccountArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAccountNotFoundException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAlreadyExistsException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAlreadyExistsForAccountException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceCurrencyMismatchException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomOpeningBalanceRepository @Inject constructor(
    private val dataSpaceManager: LocalDataSpaceManager
) : OpeningBalanceRepository {

    override fun observeAll(): Flow<List<OpeningBalance>> =
        dataSpaceManager.observeInActiveSpace { db ->
            db.openingBalanceDao().observeAll().map { rows -> rows.map { it.toDomain() } }
        }

    override suspend fun getById(id: String): OpeningBalance? =
        dataSpaceManager.readInCurrentSpace { db ->
            db.openingBalanceDao().findById(id)?.toDomain()
        }

    override suspend fun getByAccountId(accountId: String): OpeningBalance? =
        dataSpaceManager.readInCurrentSpace { db ->
            db.openingBalanceDao().findByAccountId(accountId)?.toDomain()
        }

    override suspend fun create(openingBalance: OpeningBalance) {
        dataSpaceManager.writeInCurrentSpace { db ->
            db.withWriteTransaction {
                val accountDao = db.accountDao()
                val openingBalanceDao = db.openingBalanceDao()

                if (openingBalanceDao.findById(openingBalance.id) != null) {
                    throw OpeningBalanceAlreadyExistsException(openingBalance.id)
                }
                if (openingBalanceDao.findByAccountId(openingBalance.accountId) != null) {
                    throw OpeningBalanceAlreadyExistsForAccountException(openingBalance.accountId)
                }

                val accountRow = accountDao.findById(openingBalance.accountId)
                    ?: throw OpeningBalanceAccountNotFoundException(openingBalance.accountId)
                val account = accountRow.toDomain()
                if (account.archivedAt != null) {
                    throw OpeningBalanceAccountArchivedException(openingBalance.accountId)
                }
                if (account.currency != openingBalance.amount.currency) {
                    throw OpeningBalanceCurrencyMismatchException(openingBalance.accountId)
                }

                openingBalanceDao.insert(openingBalance.toEntity())
            }
        }
    }
}
