package com.ward.expensetracker.feature.categories.domain.usecase

import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class ObserveAllCategoriesUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository
) {
    operator fun invoke(): Flow<List<Category>> = categoryRepository.observeAll()
}
