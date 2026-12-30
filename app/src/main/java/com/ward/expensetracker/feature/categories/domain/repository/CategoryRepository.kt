package com.ward.expensetracker.feature.categories.domain.repository

import com.ward.expensetracker.domain.model.Category
import java.time.Instant
import kotlinx.coroutines.flow.Flow

interface CategoryRepository {
    fun observeAll(): Flow<List<Category>>

    fun observeActive(): Flow<List<Category>>

    /** Throws [CategoryAlreadyExistsException] when the ID is already in use. */
    suspend fun create(category: Category)

    /** Throws [CategoryNotFoundException] or [CategoryAlreadyArchivedException] as applicable. */
    suspend fun updateName(id: String, name: String, updatedAt: Instant)

    /** Throws [CategoryNotFoundException] or [CategoryAlreadyArchivedException] as applicable. */
    suspend fun archive(id: String, archivedAt: Instant)

    /** Throws [CategoryNotFoundException] or [CategoryNotArchivedException] as applicable. */
    suspend fun unarchive(id: String, unarchivedAt: Instant)
}

class CategoryAlreadyExistsException(categoryId: String) :
    IllegalStateException("Category already exists: $categoryId")

class CategoryNotFoundException(categoryId: String) :
    NoSuchElementException("Category not found: $categoryId")

class CategoryAlreadyArchivedException(categoryId: String) :
    IllegalStateException("Category is already archived: $categoryId")

class CategoryNotArchivedException(categoryId: String) :
    IllegalStateException("Category is not archived: $categoryId")

