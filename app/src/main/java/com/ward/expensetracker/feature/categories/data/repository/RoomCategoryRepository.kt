package com.ward.expensetracker.feature.categories.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.room3.withWriteTransaction
import com.ward.expensetracker.core.dataspace.LocalDataSpaceManager
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.feature.categories.data.local.CategoryDao
import com.ward.expensetracker.feature.categories.data.local.toDomain
import com.ward.expensetracker.feature.categories.data.local.toEntity
import com.ward.expensetracker.feature.categories.domain.repository.CategoryAlreadyArchivedException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryAlreadyExistsException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryNotArchivedException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryNotFoundException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomCategoryRepository @Inject constructor(
    private val dataSpaceManager: LocalDataSpaceManager
) : CategoryRepository {

    override fun observeAll(): Flow<List<Category>> =
        dataSpaceManager.observeInActiveSpace { db ->
            db.categoryDao().observeAll().map { categories -> categories.map { it.toDomain() } }
        }

    override fun observeActive(): Flow<List<Category>> =
        dataSpaceManager.observeInActiveSpace { db ->
            db.categoryDao().observeActive().map { categories -> categories.map { it.toDomain() } }
        }

    override suspend fun create(category: Category) {
        dataSpaceManager.writeInCurrentSpace { db ->
            val categoryDao = db.categoryDao()
            try {
                categoryDao.insert(category.toEntity())
            } catch (failure: SQLiteConstraintException) {
                // The category table currently has only its primary-key uniqueness constraint.
                // Confirm an ID collision before translating, leaving other database errors visible.
                if (categoryDao.findById(category.id) != null) {
                    throw CategoryAlreadyExistsException(category.id)
                }
                throw failure
            }
        }
    }

    override suspend fun updateName(id: String, name: String, updatedAt: Instant) {
        dataSpaceManager.writeInCurrentSpace { db ->
            db.withWriteTransaction {
                val categoryDao = db.categoryDao()
                val entity = categoryDao.findById(id) ?: throw CategoryNotFoundException(id)
                val category = entity.toDomain()
                if (category.archivedAt != null) throw CategoryAlreadyArchivedException(id)

                // Delegate blank-name and timestamp-order validation to the Domain model.
                val updatedCategory = category.copy(name = name, updatedAt = updatedAt)
                val rowsChanged = categoryDao.updateName(
                    id = id,
                    name = updatedCategory.name,
                    updatedAtUtc = updatedCategory.updatedAt.toEpochMilli()
                )
                ensureUpdatedOneActiveCategory(categoryDao, id, rowsChanged)
            }
        }
    }

    override suspend fun archive(id: String, archivedAt: Instant) {
        dataSpaceManager.writeInCurrentSpace { db ->
            db.withWriteTransaction {
                val categoryDao = db.categoryDao()
                val entity = categoryDao.findById(id) ?: throw CategoryNotFoundException(id)
                val category = entity.toDomain()
                if (category.archivedAt != null) throw CategoryAlreadyArchivedException(id)

                // Reuse Domain validation for update/archive timestamp ordering.
                category.copy(updatedAt = archivedAt, archivedAt = archivedAt)
                val rowsChanged = categoryDao.archive(id, archivedAt.toEpochMilli())
                ensureUpdatedOneActiveCategory(categoryDao, id, rowsChanged)
            }
        }
    }

    override suspend fun unarchive(id: String, unarchivedAt: Instant) {
        dataSpaceManager.writeInCurrentSpace { db ->
            db.withWriteTransaction {
                val categoryDao = db.categoryDao()
                val entity = categoryDao.findById(id) ?: throw CategoryNotFoundException(id)
                val category = entity.toDomain()
                if (category.archivedAt == null) throw CategoryNotArchivedException(id)

                // Reuse Domain validation so unarchive/update time cannot precede category creation.
                val updatedCategory = category.copy(updatedAt = unarchivedAt, archivedAt = null)
                val rowsChanged = categoryDao.unarchive(id, updatedCategory.updatedAt.toEpochMilli())
                if (rowsChanged != 1) {
                    val latest = categoryDao.findById(id) ?: throw CategoryNotFoundException(id)
                    if (latest.archivedAtUtc == null) throw CategoryNotArchivedException(id)
                    error("Category unarchive affected $rowsChanged rows for ID '$id'")
                }
            }
        }
    }

    private suspend fun ensureUpdatedOneActiveCategory(
        categoryDao: CategoryDao,
        id: String,
        rowsChanged: Int
    ) {
        if (rowsChanged == 1) return

        val latest = categoryDao.findById(id) ?: throw CategoryNotFoundException(id)
        if (latest.archivedAtUtc != null) throw CategoryAlreadyArchivedException(id)
        error("Category update affected $rowsChanged rows for ID '$id'")
    }
}
