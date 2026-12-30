package com.ward.expensetracker.feature.categories.data.local

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class CategoryDaoTest {
    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var dao: CategoryDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        dao = database.categoryDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun insertsAndMapsBothCategoryTypes() = runBlocking {
        val income = category(id = "salary", type = CategoryType.INCOME)
        val expense = category(id = "food", type = CategoryType.EXPENSE)

        dao.insert(income.toEntity())
        dao.insert(expense.toEntity())

        assertEquals("INCOME", income.toEntity().categoryType)
        assertEquals("EXPENSE", expense.toEntity().categoryType)
        assertEquals(income, dao.findById(income.id)?.toDomain())
        assertEquals(expense, dao.findById(expense.id)?.toDomain())
        assertNull(dao.findById("missing"))
    }

    @Test
    fun observesAllAndActiveCategoriesInStableNameOrder() = runBlocking {
        dao.insert(category(id = "food", name = "Food").toEntity())
        dao.insert(category(id = "salary", name = "Salary", type = CategoryType.INCOME).toEntity())
        dao.insert(
            category(id = "old", name = "Archived", archivedAt = instant.plusSeconds(1)).toEntity()
        )

        assertEquals(
            listOf("Archived", "Food", "Salary"),
            dao.observeAll().first().map { it.name }
        )
        assertEquals(
            listOf("Food", "Salary"),
            dao.observeActive().first().map { it.name }
        )
    }

    @Test
    fun duplicateIdIsRejectedWithoutReplacingExistingCategory() = runBlocking {
        dao.insert(category().toEntity())

        assertThrows(RuntimeException::class.java) {
            runBlocking { dao.insert(category(name = "Replacement").toEntity()) }
        }

        assertEquals("Food", dao.findById("food")?.name)
    }

    @Test
    fun updateNameChangesOnlyActiveCategoryNameAndTimestamp() = runBlocking {
        val original = category(type = CategoryType.INCOME)
        dao.insert(original.toEntity())
        val updatedAt = instant.plusSeconds(1)

        assertEquals(1, dao.updateName(original.id, "Wages", updatedAt.toEpochMilli()))
        val updated = dao.findById(original.id)!!.toDomain()
        assertEquals("Wages", updated.name)
        assertEquals(CategoryType.INCOME, updated.type)
        assertEquals(updatedAt, updated.updatedAt)
        assertEquals(0, dao.updateName("missing", "Name", updatedAt.toEpochMilli()))
    }

    @Test
    fun updateOfArchivedCategoryReturnsZeroAndDoesNotChangeIt() = runBlocking {
        val archivedAt = instant.plusSeconds(1)
        val archived = category(archivedAt = archivedAt)
        dao.insert(archived.toEntity())

        assertEquals(0, dao.updateName(archived.id, "Changed", archivedAt.plusSeconds(1).toEpochMilli()))
        assertEquals(archived, dao.findById(archived.id)?.toDomain())
    }

    @Test
    fun archiveRequiresExistingActiveCategoryAndRepeatedArchiveReturnsZero() = runBlocking {
        dao.insert(category().toEntity())
        val archivedAt = instant.plusSeconds(1)

        assertEquals(0, dao.archive("missing", archivedAt.toEpochMilli()))
        assertEquals(1, dao.archive("food", archivedAt.toEpochMilli()))
        assertEquals(0, dao.archive("food", archivedAt.plusSeconds(1).toEpochMilli()))
        assertEquals(archivedAt.toEpochMilli(), dao.findById("food")?.archivedAtUtc)
        assertEquals(0, dao.observeActive().first().size)
        assertEquals(1, dao.observeAll().first().size)
    }

    @Test
    fun unarchiveRequiresExistingArchivedCategoryAndRepeatedUnarchiveReturnsZero() = runBlocking {
        dao.insert(category().toEntity())
        val archivedAt = instant.plusSeconds(1)
        dao.archive("food", archivedAt.toEpochMilli())

        val unarchivedAt = instant.plusSeconds(2)
        assertEquals(0, dao.unarchive("missing", unarchivedAt.toEpochMilli()))
        assertEquals(1, dao.unarchive("food", unarchivedAt.toEpochMilli()))
        assertEquals(0, dao.unarchive("food", unarchivedAt.plusSeconds(1).toEpochMilli()))
        assertNull(dao.findById("food")?.archivedAtUtc)
        assertEquals(unarchivedAt.toEpochMilli(), dao.findById("food")?.updatedAtUtc)
        assertEquals(1, dao.observeActive().first().size)
    }

    @Test
    fun mapperRejectsUnknownTypeAndInvalidTimestampOrdering() {
        val valid = category().toEntity()

        assertThrows(IllegalStateException::class.java) {
            valid.copy(categoryType = "TRANSFER").toDomain()
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(updatedAtUtc = baseCreatedAt.toEpochMilli() - 1).toDomain()
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(archivedAtUtc = baseCreatedAt.toEpochMilli() - 1).toDomain()
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(archivedAtUtc = baseUpdatedAt.toEpochMilli() - 1).toDomain()
        }
    }

    @Test
    fun mapperStoresAndRestoresEpochMillisecondTimestamps() {
        val category = category(
            createdAt = Instant.parse("2026-12-16T10:00:00.123Z"),
            updatedAt = Instant.parse("2026-12-16T10:00:01.456Z"),
            archivedAt = Instant.parse("2026-12-16T10:00:02.789Z")
        )

        val entity = category.toEntity()

        assertEquals(category.createdAt.toEpochMilli(), entity.createdAtUtc)
        assertEquals(category.updatedAt.toEpochMilli(), entity.updatedAtUtc)
        assertEquals(category.archivedAt?.toEpochMilli(), entity.archivedAtUtc)
        assertEquals(category, entity.toDomain())
    }

    private fun category(
        id: String = "food",
        name: String = "Food",
        type: CategoryType = CategoryType.EXPENSE,
        createdAt: Instant = baseCreatedAt,
        updatedAt: Instant = baseUpdatedAt,
        archivedAt: Instant? = null
    ) = Category(id, name, type, createdAt, updatedAt, archivedAt)

    private companion object {
        val baseCreatedAt = Instant.parse("2026-12-16T10:00:00Z")
        val baseUpdatedAt = Instant.parse("2026-12-16T10:00:00Z")
        val instant = Instant.parse("2026-12-16T10:00:00Z")
    }
}
