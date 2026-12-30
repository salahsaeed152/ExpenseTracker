package com.ward.expensetracker.feature.categories.presentation.viewmodel

import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.categories.domain.repository.CategoryAlreadyArchivedException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryAlreadyExistsException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryNotArchivedException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryNotFoundException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import com.ward.expensetracker.feature.categories.domain.usecase.ArchiveCategoryUseCase
import com.ward.expensetracker.feature.categories.domain.usecase.CreateCategoryUseCase
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveAllCategoriesUseCase
import com.ward.expensetracker.feature.categories.domain.usecase.UnarchiveCategoryUseCase
import com.ward.expensetracker.feature.categories.domain.usecase.UpdateCategoryNameUseCase
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesViewModelTest {
    private lateinit var dispatcher: TestDispatcher
    private lateinit var categoryRepository: FakeCategoryRepository

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        categoryRepository = FakeCategoryRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = CategoriesViewModel(
        observeAllCategories = ObserveAllCategoriesUseCase(categoryRepository),
        createCategoryUseCase = CreateCategoryUseCase(categoryRepository),
        updateCategoryNameUseCase = UpdateCategoryNameUseCase(categoryRepository),
        archiveCategoryUseCase = ArchiveCategoryUseCase(categoryRepository),
        unarchiveCategoryUseCase = UnarchiveCategoryUseCase(categoryRepository)
    )

    @Test
    fun initialStateIsLoadingUntilStreamEmits() = runTest(dispatcher) {
        val vm = viewModel()
        assertTrue(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.hasObservedCategories)
        runCurrent()

        val food = category("food", "Food", CategoryType.EXPENSE)
        val salary = category("salary", "Salary", CategoryType.INCOME)
        categoryRepository.allCategories.emit(listOf(food, salary))
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.hasObservedCategories)
        assertEquals(2, vm.uiState.value.categories.size)
    }

    @Test
    fun filterTogglesActiveAndArchivedCategories() = runTest(dispatcher) {
        val vm = viewModel()
        val active = category("food", "Food", CategoryType.EXPENSE)
        val archived = category("old", "Old Bills", CategoryType.EXPENSE, archivedAt = timestamp)
        categoryRepository.allCategories.emit(listOf(active, archived))
        advanceUntilIdle()

        assertEquals(CategoriesFilter.ACTIVE, vm.uiState.value.filter)
        vm.setFilter(CategoriesFilter.ARCHIVED)
        assertEquals(CategoriesFilter.ARCHIVED, vm.uiState.value.filter)
    }

    @Test
    fun createCategoryTrimsNameSucceedsAndCallsCallback() = runTest(dispatcher) {
        val vm = viewModel()
        categoryRepository.allCategories.emit(emptyList())
        advanceUntilIdle()

        var successCalled = false
        vm.createCategory("  Health  ", CategoryType.EXPENSE) {
            successCalled = true
        }
        advanceUntilIdle()

        assertTrue(successCalled)
        assertEquals("Health", categoryRepository.createdCategory?.name)
        assertEquals(CategoryType.EXPENSE, categoryRepository.createdCategory?.type)
        assertNull(vm.uiState.value.mutationError)
    }

    @Test
    fun createCategoryWithBlankNameSetsBlankNameError() = runTest(dispatcher) {
        val vm = viewModel()
        var successCalled = false

        vm.createCategory("   ", CategoryType.EXPENSE) {
            successCalled = true
        }
        advanceUntilIdle()

        assertFalse(successCalled)
        assertEquals(CategoriesMutationError.BLANK_NAME, vm.uiState.value.mutationError)
        assertEquals(0, categoryRepository.createCalls)
    }

    @Test
    fun createCategoryAllowsSameNameDifferentType() = runTest(dispatcher) {
        val vm = viewModel()
        categoryRepository.allCategories.emit(listOf(category("other-exp", "Other", CategoryType.EXPENSE)))
        advanceUntilIdle()

        var successCalled = false
        vm.createCategory("Other", CategoryType.INCOME) {
            successCalled = true
        }
        advanceUntilIdle()

        assertTrue(successCalled)
        assertEquals(1, categoryRepository.createCalls)
        assertEquals("Other", categoryRepository.createdCategory?.name)
        assertEquals(CategoryType.INCOME, categoryRepository.createdCategory?.type)
    }

    @Test
    fun updateCategoryNameTrimsAndSucceeds() = runTest(dispatcher) {
        val vm = viewModel()
        categoryRepository.allCategories.emit(listOf(category("food", "Food", CategoryType.EXPENSE)))
        advanceUntilIdle()

        var successCalled = false
        vm.updateCategoryName("food", "  Groceries  ") {
            successCalled = true
        }
        advanceUntilIdle()

        assertTrue(successCalled)
        assertEquals("food", categoryRepository.updatedId)
        assertEquals("Groceries", categoryRepository.updatedName)
        assertNull(vm.uiState.value.mutationError)
    }

    @Test
    fun updateCategoryNameWithBlankNameSetsBlankNameError() = runTest(dispatcher) {
        val vm = viewModel()
        var successCalled = false

        vm.updateCategoryName("food", "   ") {
            successCalled = true
        }
        advanceUntilIdle()

        assertFalse(successCalled)
        assertEquals(CategoriesMutationError.BLANK_NAME, vm.uiState.value.mutationError)
        assertEquals(0, categoryRepository.updateCalls)
    }

    @Test
    fun archiveCategorySucceeds() = runTest(dispatcher) {
        val vm = viewModel()
        categoryRepository.allCategories.emit(listOf(category("food", "Food", CategoryType.EXPENSE)))
        advanceUntilIdle()

        var successCalled = false
        vm.archiveCategory("food") {
            successCalled = true
        }
        advanceUntilIdle()

        assertTrue(successCalled)
        assertEquals("food", categoryRepository.archivedId)
        assertEquals(1, categoryRepository.archiveCalls)
        assertNull(vm.uiState.value.mutationError)
    }

    @Test
    fun restoreCategorySucceeds() = runTest(dispatcher) {
        val vm = viewModel()
        categoryRepository.allCategories.emit(
            listOf(category("food", "Food", CategoryType.EXPENSE, archivedAt = timestamp))
        )
        advanceUntilIdle()

        var successCalled = false
        vm.restoreCategory("food") {
            successCalled = true
        }
        advanceUntilIdle()

        assertTrue(successCalled)
        assertEquals("food", categoryRepository.unarchivedId)
        assertEquals(1, categoryRepository.unarchiveCalls)
        assertNull(vm.uiState.value.mutationError)
    }

    @Test
    fun mapsDomainExceptionsToMutationErrors() = runTest(dispatcher) {
        val vm = viewModel()
        categoryRepository.allCategories.emit(emptyList())
        advanceUntilIdle()

        categoryRepository.mutationFailure = CategoryAlreadyExistsException("dup")
        vm.createCategory("New", CategoryType.EXPENSE) {}
        advanceUntilIdle()
        assertEquals(CategoriesMutationError.DUPLICATE_NAME, vm.uiState.value.mutationError)

        categoryRepository.mutationFailure = CategoryNotFoundException("missing")
        vm.archiveCategory("missing") {}
        advanceUntilIdle()
        assertEquals(CategoriesMutationError.CATEGORY_NOT_FOUND, vm.uiState.value.mutationError)

        categoryRepository.mutationFailure = CategoryAlreadyArchivedException("arch")
        vm.archiveCategory("arch") {}
        advanceUntilIdle()
        assertEquals(CategoriesMutationError.ALREADY_ARCHIVED, vm.uiState.value.mutationError)

        categoryRepository.mutationFailure = CategoryNotArchivedException("act")
        vm.restoreCategory("act") {}
        advanceUntilIdle()
        assertEquals(CategoriesMutationError.NOT_ARCHIVED, vm.uiState.value.mutationError)

        categoryRepository.mutationFailure = RuntimeException("boom")
        vm.archiveCategory("boom") {}
        advanceUntilIdle()
        assertEquals(CategoriesMutationError.UNEXPECTED, vm.uiState.value.mutationError)

        vm.clearMutationError()
        assertNull(vm.uiState.value.mutationError)
    }

    @Test
    fun observationErrorAndRetry() = runTest(dispatcher) {
        categoryRepository.allFlowFactory = { flow { throw IllegalStateException("db failed") } }
        val vm = viewModel()
        advanceUntilIdle()

        assertEquals(CategoriesObservationError.UNEXPECTED, vm.uiState.value.observationError)
        assertFalse(vm.uiState.value.isLoading)

        categoryRepository.allFlowFactory = null
        vm.retry()
        advanceUntilIdle()

        categoryRepository.allCategories.emit(listOf(category("food", "Food", CategoryType.EXPENSE)))
        advanceUntilIdle()

        assertNull(vm.uiState.value.observationError)
        assertTrue(vm.uiState.value.hasObservedCategories)
        assertEquals(1, vm.uiState.value.categories.size)
    }

    @Test
    fun clearErrorClearsBothObservationAndMutationErrors() = runTest(dispatcher) {
        categoryRepository.allFlowFactory = { flow { throw IllegalStateException("db failed") } }
        val vm = viewModel()
        advanceUntilIdle()
        vm.createCategory("   ", CategoryType.EXPENSE) {}
        advanceUntilIdle()

        assertEquals(CategoriesObservationError.UNEXPECTED, vm.uiState.value.observationError)
        assertEquals(CategoriesMutationError.BLANK_NAME, vm.uiState.value.mutationError)

        vm.clearError()

        assertNull(vm.uiState.value.observationError)
        assertNull(vm.uiState.value.mutationError)
    }

    private fun category(
        id: String,
        name: String,
        type: CategoryType,
        archivedAt: Instant? = null
    ) = Category(
        id = id,
        name = name,
        type = type,
        createdAt = timestamp,
        updatedAt = timestamp,
        archivedAt = archivedAt
    )

    private class FakeCategoryRepository : CategoryRepository {
        val allCategories = MutableSharedFlow<List<Category>>(extraBufferCapacity = 4)
        var allFlowFactory: (() -> Flow<List<Category>>)? = null
        var mutationFailure: Exception? = null

        var createCalls = 0
        var updateCalls = 0
        var archiveCalls = 0
        var unarchiveCalls = 0

        var createdCategory: Category? = null
        var updatedId: String? = null
        var updatedName: String? = null
        var archivedId: String? = null
        var unarchivedId: String? = null

        override fun observeAll(): Flow<List<Category>> {
            allFlowFactory?.let { return it() }
            return allCategories
        }

        override fun observeActive(): Flow<List<Category>> = emptyFlow()

        override suspend fun create(category: Category) {
            createCalls++
            mutationFailure?.let { throw it }
            createdCategory = category
        }

        override suspend fun updateName(id: String, name: String, updatedAt: Instant) {
            updateCalls++
            mutationFailure?.let { throw it }
            updatedId = id
            updatedName = name
        }

        override suspend fun archive(id: String, archivedAt: Instant) {
            archiveCalls++
            mutationFailure?.let { throw it }
            archivedId = id
        }

        override suspend fun unarchive(id: String, unarchivedAt: Instant) {
            unarchiveCalls++
            mutationFailure?.let { throw it }
            unarchivedId = id
        }
    }

    private companion object {
        val timestamp: Instant = Instant.parse("2026-12-16T10:00:00Z")
    }
}
