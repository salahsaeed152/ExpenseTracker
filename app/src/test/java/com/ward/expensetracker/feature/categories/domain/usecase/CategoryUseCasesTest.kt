package com.ward.expensetracker.feature.categories.domain.usecase

import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class CategoryUseCasesTest {
    @Test
    fun observeAllCategoriesDelegatesAndPreservesFlowEmissions() = runBlocking {
        val first = listOf(category(id = "food"))
        val archived = category(
            id = "old",
            updatedAt = timestamp.plusSeconds(1),
            archivedAt = timestamp.plusSeconds(1)
        )
        val second = listOf(first.single(), archived)
        val fake = FakeCategoryRepository().apply {
            allCategoriesFlow = flowOf(first, second)
        }
        val useCase = ObserveAllCategoriesUseCase(fake)

        val resultFlow = useCase()

        assertSame(fake.allCategoriesFlow, resultFlow)
        assertEquals(listOf(first, second), resultFlow.toList())
        assertEquals(1, fake.observeAllCalls)
    }

    @Test
    fun observeActiveCategoriesDelegatesAndPreservesFlowEmissions() = runBlocking {
        val first = listOf(category(id = "food"))
        val second = listOf(
            category(id = "food"),
            category(id = "salary", type = CategoryType.INCOME)
        )
        val fake = FakeCategoryRepository().apply {
            activeCategoriesFlow = flowOf(first, second)
        }
        val useCase = ObserveActiveCategoriesUseCase(fake)

        val resultFlow = useCase()

        assertSame(fake.activeCategoriesFlow, resultFlow)
        assertEquals(listOf(first, second), resultFlow.toList())
        assertEquals(1, fake.observeActiveCalls)
    }

    @Test
    fun createCategoryForwardsCategory() = runBlocking {
        val fake = FakeCategoryRepository()
        val expected = category()

        CreateCategoryUseCase(fake)(expected)

        assertEquals(expected, fake.createdCategory)
        assertEquals(1, fake.createCalls)
    }

    @Test
    fun updateCategoryNameForwardsArguments() = runBlocking {
        val fake = FakeCategoryRepository()
        val updatedAt = timestamp.plusSeconds(5)

        UpdateCategoryNameUseCase(fake)("category", "Groceries", updatedAt)

        assertEquals("category", fake.updatedId)
        assertEquals("Groceries", fake.updatedName)
        assertEquals(updatedAt, fake.updatedAt)
        assertEquals(1, fake.updateCalls)
    }

    @Test
    fun archiveCategoryForwardsArguments() = runBlocking {
        val fake = FakeCategoryRepository()
        val archivedAt = timestamp.plusSeconds(10)

        ArchiveCategoryUseCase(fake)("category", archivedAt)

        assertEquals("category", fake.archivedId)
        assertEquals(archivedAt, fake.archivedAt)
        assertEquals(1, fake.archiveCalls)
    }

    @Test
    fun unarchiveCategoryForwardsArguments() = runBlocking {
        val fake = FakeCategoryRepository()
        val unarchivedAt = timestamp.plusSeconds(15)

        UnarchiveCategoryUseCase(fake)("category", unarchivedAt)

        assertEquals("category", fake.unarchivedId)
        assertEquals(unarchivedAt, fake.unarchivedAt)
        assertEquals(1, fake.unarchiveCalls)
    }

    @Test
    fun repositoryExceptionsPropagateUnchanged() {
        val failure = IllegalStateException("repository failure")
        val fake = FakeCategoryRepository().apply {
            createFailure = failure
            updateFailure = failure
            archiveFailure = failure
            unarchiveFailure = failure
            activeCategoriesFlow = flow { throw failure }
            allCategoriesFlow = flow { throw failure }
        }

        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { CreateCategoryUseCase(fake)(category()) }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { UpdateCategoryNameUseCase(fake)("category", "Name", timestamp) }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { ArchiveCategoryUseCase(fake)("category", timestamp) }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { UnarchiveCategoryUseCase(fake)("category", timestamp) }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { ObserveActiveCategoriesUseCase(fake)().toList() }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { ObserveAllCategoriesUseCase(fake)().toList() }
        })
    }

    private fun category(
        id: String = "category",
        type: CategoryType = CategoryType.EXPENSE,
        updatedAt: Instant = timestamp,
        archivedAt: Instant? = null
    ) = Category(
        id = id,
        name = "Category $id",
        type = type,
        createdAt = timestamp,
        updatedAt = updatedAt,
        archivedAt = archivedAt
    )

    private class FakeCategoryRepository : CategoryRepository {
        var allCategoriesFlow: Flow<List<Category>> = emptyFlow()
        var activeCategoriesFlow: Flow<List<Category>> = emptyFlow()
        var observeAllCalls = 0
        var observeActiveCalls = 0
        var createCalls = 0
        var updateCalls = 0
        var archiveCalls = 0
        var unarchiveCalls = 0
        var createdCategory: Category? = null
        var updatedId: String? = null
        var updatedName: String? = null
        var updatedAt: Instant? = null
        var archivedId: String? = null
        var archivedAt: Instant? = null
        var unarchivedId: String? = null
        var unarchivedAt: Instant? = null
        var createFailure: RuntimeException? = null
        var updateFailure: RuntimeException? = null
        var archiveFailure: RuntimeException? = null
        var unarchiveFailure: RuntimeException? = null

        override fun observeAll(): Flow<List<Category>> {
            observeAllCalls++
            return allCategoriesFlow
        }

        override fun observeActive(): Flow<List<Category>> {
            observeActiveCalls++
            return activeCategoriesFlow
        }

        override suspend fun create(category: Category) {
            createCalls++
            createFailure?.let { throw it }
            createdCategory = category
        }

        override suspend fun updateName(id: String, name: String, updatedAt: Instant) {
            updateCalls++
            updateFailure?.let { throw it }
            updatedId = id
            updatedName = name
            this.updatedAt = updatedAt
        }

        override suspend fun archive(id: String, archivedAt: Instant) {
            archiveCalls++
            archiveFailure?.let { throw it }
            archivedId = id
            this.archivedAt = archivedAt
        }

        override suspend fun unarchive(id: String, unarchivedAt: Instant) {
            unarchiveCalls++
            unarchiveFailure?.let { throw it }
            unarchivedId = id
            this.unarchivedAt = unarchivedAt
        }
    }

    private companion object {
        val timestamp = Instant.parse("2026-12-16T10:00:00Z")
    }
}
