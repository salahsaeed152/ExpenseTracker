package com.ward.expensetracker.feature.categories.domain.usecase

import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import javax.inject.Inject

class CreateCategoryUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository
) {
    suspend operator fun invoke(category: Category) = categoryRepository.create(category)
}
