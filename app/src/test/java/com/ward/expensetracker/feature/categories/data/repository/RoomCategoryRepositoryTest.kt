package com.ward.expensetracker.feature.categories.data.repository

import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.categories.data.local.toDomain
import com.ward.expensetracker.feature.categories.data.local.toEntity
import com.ward.expensetracker.feature.categories.domain.repository.CategoryAlreadyArchivedException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryAlreadyExistsException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryNotArchivedException
import com.ward.expensetracker.feature.categories.domain.repository.CategoryNotFoundException
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class RoomCategoryRepositoryTest {
    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var repository: RoomCategoryRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        ).setDriver(AndroidSQLiteDriver()).build()
        repository = RoomCategoryRepository(TestDataSpaceFactory.forDatabase(database))
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun observesOnlyActiveCategoriesAndMapsBothTypes() = runBlocking {
        val income = category(id = "salary", type = CategoryType.INCOME)
        val expense = category(id = "food", type = CategoryType.EXPENSE)
        val archived = category(
            id = "old",
            type = CategoryType.EXPENSE,
            updatedAt = timestamp.plusSeconds(1),
            archivedAt = timestamp.plusSeconds(1)
        )
        listOf(income, expense, archived).forEach { database.categoryDao().insert(it.toEntity()) }

        assertEquals(
            listOf(expense, income),
            repository.observeActive().first()
        )
    }

    @Test
    fun observesAllCategoriesIncludingArchivedWhileObserveActiveExcludesArchived() = runBlocking {
        val income = category(id = "salary", name = "Salary", type = CategoryType.INCOME)
        val expense = category(id = "food", name = "Food", type = CategoryType.EXPENSE)
        val archived = category(
            id = "old",
            name = "Legacy Bills",
            type = CategoryType.EXPENSE,
            updatedAt = timestamp.plusSeconds(1),
            archivedAt = timestamp.plusSeconds(1)
        )
        listOf(income, expense, archived).forEach { database.categoryDao().insert(it.toEntity()) }

        assertEquals(
            listOf(expense, archived, income),
            repository.observeAll().first()
        )
        assertEquals(
            listOf(expense, income),
            repository.observeActive().first()
        )
    }

    @Test
    fun createsCategoryAndAllowsDuplicateNames() = runBlocking {
        val first = category(id = "first", name = "Other")
        val second = category(id = "second", name = "Other", type = CategoryType.INCOME)

        repository.create(first)
        repository.create(second)

        assertEquals(first, database.categoryDao().findById(first.id)?.toDomain())
        assertEquals(second, database.categoryDao().findById(second.id)?.toDomain())
    }

    @Test
    fun duplicateIdThrowsCategoryAlreadyExistsWithoutReplacingRow() = runBlocking {
        val original = category()
        repository.create(original)

        assertThrows(CategoryAlreadyExistsException::class.java) {
            runBlocking { repository.create(original.copy(name = "Replacement")) }
        }
        assertEquals(original, database.categoryDao().findById(original.id)?.toDomain())
    }

    @Test
    fun renamesActiveCategoryAndPreservesType() = runBlocking {
        val original = category(type = CategoryType.INCOME)
        repository.create(original)
        val updatedAt = timestamp.plusSeconds(1)

        repository.updateName(original.id, "Wages", updatedAt)

        assertEquals(
            original.copy(name = "Wages", updatedAt = updatedAt),
            database.categoryDao().findById(original.id)?.toDomain()
        )
    }

    @Test
    fun archivesActiveCategory() = runBlocking {
        val original = category()
        repository.create(original)
        val archivedAt = timestamp.plusSeconds(1)

        repository.archive(original.id, archivedAt)

        assertEquals(
            original.copy(updatedAt = archivedAt, archivedAt = archivedAt),
            database.categoryDao().findById(original.id)?.toDomain()
        )
        assertEquals(emptyList<Category>(), repository.observeActive().first())
    }

    @Test
    fun unarchivesArchivedCategoryRestoringToActive() = runBlocking {
        val original = category()
        repository.create(original)
        val archivedAt = timestamp.plusSeconds(1)
        repository.archive(original.id, archivedAt)

        val unarchivedAt = timestamp.plusSeconds(2)
        repository.unarchive(original.id, unarchivedAt)

        val restored = database.categoryDao().findById(original.id)?.toDomain()
        assertEquals(original.copy(updatedAt = unarchivedAt, archivedAt = null), restored)
        assertEquals(listOf(restored), repository.observeActive().first())
    }

    @Test
    fun unarchivingMissingOrActiveCategoryThrowsDomainException() = runBlocking {
        assertThrows(CategoryNotFoundException::class.java) {
            runBlocking { repository.unarchive("missing", timestamp) }
        }

        val active = category()
        repository.create(active)
        assertThrows(CategoryNotArchivedException::class.java) {
            runBlocking { repository.unarchive(active.id, timestamp.plusSeconds(1)) }
        }
        Unit
    }

    @Test
    fun unarchiveBeforeCreationIsRejectedWithoutModifyingCategory() = runBlocking {
        val original = category()
        repository.create(original)
        val archivedAt = timestamp.plusSeconds(10)
        repository.archive(original.id, archivedAt)

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.unarchive(original.id, timestamp.minusMillis(1)) }
        }

        val unchanged = database.categoryDao().findById(original.id)?.toDomain()
        assertEquals(original.copy(updatedAt = archivedAt, archivedAt = archivedAt), unchanged)
    }

    @Test
    fun missingAndArchivedCategoriesAreDistinguishedForRenameAndArchive(): Unit = runBlocking {
        assertThrows(CategoryNotFoundException::class.java) {
            runBlocking { repository.updateName("missing", "Name", timestamp) }
        }
        assertThrows(CategoryNotFoundException::class.java) {
            runBlocking { repository.archive("missing", timestamp) }
        }

        val archivedAt = timestamp.plusSeconds(1)
        repository.create(
            category(updatedAt = archivedAt, archivedAt = archivedAt)
        )
        assertThrows(CategoryAlreadyArchivedException::class.java) {
            runBlocking { repository.updateName("category", "Name", archivedAt.plusSeconds(1)) }
        }
        assertThrows(CategoryAlreadyArchivedException::class.java) {
            runBlocking { repository.archive("category", archivedAt.plusSeconds(1)) }
        }
        Unit
    }

    @Test
    fun invalidNameAndTimestampsAreRejectedWithoutChangingStoredCategory() = runBlocking {
        val original = category()
        repository.create(original)

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.updateName(original.id, " ", timestamp.plusSeconds(1)) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.updateName(original.id, "Updated", timestamp.minusMillis(1)) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.archive(original.id, timestamp.minusMillis(1)) }
        }
        assertEquals(original, database.categoryDao().findById(original.id)?.toDomain())
    }

    @Test
    fun unexpectedZeroAffectedRowsAreNotTreatedAsSuccess() = runBlocking {
        val original = category()
        repository.create(original)
        database.useWriterConnection { connection ->
            connection.usePrepared(
                "CREATE TRIGGER ignore_category_name BEFORE UPDATE OF name ON categories " +
                    "BEGIN SELECT RAISE(IGNORE); END"
            ) { it.step() }
        }

        val failure = assertThrows(IllegalStateException::class.java) {
            runBlocking { repository.updateName(original.id, "Ignored", timestamp.plusSeconds(1)) }
        }

        assertEquals("Category update affected 0 rows for ID 'category'", failure.message)
        assertEquals(original, database.categoryDao().findById(original.id)?.toDomain())
    }

    @Test
    fun archiveAlsoRejectsUnexpectedZeroAffectedRows() = runBlocking {
        val original = category()
        repository.create(original)
        database.useWriterConnection { connection ->
            connection.usePrepared(
                "CREATE TRIGGER ignore_category_archive BEFORE UPDATE OF archivedAtUtc ON categories " +
                    "BEGIN SELECT RAISE(IGNORE); END"
            ) { it.step() }
        }

        assertThrows(IllegalStateException::class.java) {
            runBlocking { repository.archive(original.id, timestamp.plusSeconds(1)) }
        }
        assertEquals(original, database.categoryDao().findById(original.id)?.toDomain())
    }

    private fun category(
        id: String = "category",
        name: String = "Food",
        type: CategoryType = CategoryType.EXPENSE,
        createdAt: Instant = timestamp,
        updatedAt: Instant = timestamp,
        archivedAt: Instant? = null
    ) = Category(id, name, type, createdAt, updatedAt, archivedAt)

    private companion object {
        val timestamp = Instant.parse("2026-12-16T10:00:00Z")
    }
}
