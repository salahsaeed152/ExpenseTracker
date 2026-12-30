package com.ward.expensetracker.feature.categories.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.categories.domain.repository.CategoryAlreadyArchivedException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryAlreadyExistsException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryNotArchivedException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryNotFoundException
import com.ward.expensetracker.feature.categories.domain.usecase.ArchiveCategoryUseCase
import com.ward.expensetracker.feature.categories.domain.usecase.CreateCategoryUseCase
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveAllCategoriesUseCase
import com.ward.expensetracker.feature.categories.domain.usecase.UnarchiveCategoryUseCase
import com.ward.expensetracker.feature.categories.domain.usecase.UpdateCategoryNameUseCase
import com.ward.expensetracker.feature.categories.presentation.model.toUiModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class CategoriesViewModel @Inject constructor(
    private val observeAllCategories: ObserveAllCategoriesUseCase,
    private val createCategoryUseCase: CreateCategoryUseCase,
    private val updateCategoryNameUseCase: UpdateCategoryNameUseCase,
    private val archiveCategoryUseCase: ArchiveCategoryUseCase,
    private val unarchiveCategoryUseCase: UnarchiveCategoryUseCase
) : ViewModel() {
    private val mutationLock = Any()
    private val _uiState = MutableStateFlow(CategoriesUiState())
    val uiState: StateFlow<CategoriesUiState> = _uiState.asStateFlow()

    private var allCategories: List<Category> = emptyList()
    private var categoriesObserved = false
    private var observationError: CategoriesObservationError? = null
    private var categoriesJob: Job? = null

    init {
        startObservation()
    }

    fun retry() {
        if (observationError != null || categoriesJob?.isActive != true) {
            startObservation()
        }
        rebuildUiState()
    }

    fun setFilter(filter: CategoriesFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun createCategory(name: String, type: CategoryType, onSuccess: () -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(mutationError = CategoriesMutationError.BLANK_NAME) }
            return
        }
        val now = Instant.now()
        val category = Category(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            type = type,
            createdAt = now,
            updatedAt = now
        )
        runMutation(CategoryOperation.CREATE, onSuccess) {
            createCategoryUseCase(category)
        }
    }

    fun updateCategoryName(id: String, name: String, onSuccess: () -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(mutationError = CategoriesMutationError.BLANK_NAME) }
            return
        }
        val updatedAt = Instant.now()
        runMutation(CategoryOperation.UPDATE_NAME, onSuccess) {
            updateCategoryNameUseCase(id, trimmed, updatedAt)
        }
    }

    fun archiveCategory(id: String, onSuccess: () -> Unit) {
        val archivedAt = Instant.now()
        runMutation(CategoryOperation.ARCHIVE, onSuccess) {
            archiveCategoryUseCase(id, archivedAt)
        }
    }

    fun restoreCategory(id: String, onSuccess: () -> Unit) {
        val unarchivedAt = Instant.now()
        runMutation(CategoryOperation.RESTORE, onSuccess) {
            unarchiveCategoryUseCase(id, unarchivedAt)
        }
    }

    fun clearError() {
        observationError = null
        _uiState.update {
            it.copy(
                observationError = null,
                mutationError = null
            )
        }
    }

    fun clearMutationError() {
        _uiState.update { it.copy(mutationError = null) }
    }

    private fun startObservation() {
        categoriesJob?.cancel()
        observationError = null
        categoriesJob = viewModelScope.launch {
            observeAllCategories()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    observationError = CategoriesObservationError.UNEXPECTED
                    rebuildUiState()
                }
                .collect { categories ->
                    allCategories = categories
                    categoriesObserved = true
                    observationError = null
                    rebuildUiState()
                }
        }
    }

    private fun rebuildUiState() {
        val categoryItems = allCategories.map { it.toUiModel() }
        _uiState.update { current ->
            current.copy(
                categories = categoryItems,
                isLoading = !categoriesObserved && observationError == null,
                hasObservedCategories = categoriesObserved,
                observationError = observationError
            )
        }
    }

    private fun runMutation(
        operation: CategoryOperation,
        onSuccess: () -> Unit,
        action: suspend () -> Unit
    ) {
        val accepted = synchronized(mutationLock) {
            if (_uiState.value.activeOperation != null) {
                false
            } else {
                _uiState.update { it.copy(activeOperation = operation, mutationError = null) }
                true
            }
        }
        if (!accepted) return

        val mutationJob = viewModelScope.launch {
            try {
                action()
                onSuccess()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                _uiState.update { it.copy(mutationError = failure.toMutationError()) }
            }
        }
        mutationJob.invokeOnCompletion {
            synchronized(mutationLock) {
                _uiState.update { it.copy(activeOperation = null) }
            }
        }
    }

    private fun Exception.toMutationError(): CategoriesMutationError = when (this) {
        is CategoryAlreadyExistsException -> CategoriesMutationError.DUPLICATE_NAME
        is CategoryNotFoundException -> CategoriesMutationError.CATEGORY_NOT_FOUND
        is CategoryAlreadyArchivedException -> CategoriesMutationError.ALREADY_ARCHIVED
        is CategoryNotArchivedException -> CategoriesMutationError.NOT_ARCHIVED
        else -> CategoriesMutationError.UNEXPECTED
    }
}
