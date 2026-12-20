package com.ward.expensetracker.feature.categories.domain.usecase

import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import java.time.Instant
import javax.inject.Inject

class ArchiveCategoryUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository
) {
    suspend operator fun invoke(id: String, archivedAt: Instant) =
        categoryRepository.archive(id, archivedAt)
}
