package com.ward.expensetracker.feature.categories.presentation.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.categories.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.categories.presentation.viewmodel.CategoriesFilter
import com.ward.expensetracker.feature.categories.presentation.viewmodel.CategoriesUiState
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CategoriesLocalizationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "en-w412dp-h915dp")
    fun englishCategoriesContent_rendersExpectedTextAndTabs() {
        val categories = listOf(
            CategoryUiModel(id = "c1", name = "Groceries", type = CategoryType.EXPENSE, isArchived = false),
            CategoryUiModel(id = "c2", name = "Salary", type = CategoryType.INCOME, isArchived = false)
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    CategoriesContent(
                        uiState = CategoriesUiState(
                            categories = categories,
                            filter = CategoriesFilter.ACTIVE,
                            isLoading = false,
                            hasObservedCategories = true
                        ),
                        onBack = {},
                        onFilterChanged = {},
                        onAddCategory = {},
                        onRenameCategory = {},
                        onArchiveCategory = {},
                        onRestoreCategory = {},
                        onRetryObservation = {},
                        onDismissMutationError = {},
                        onDismissObservationError = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Categories").assertIsDisplayed()
        composeRule.onNodeWithText("Active").assertIsDisplayed()
        composeRule.onNodeWithText("Archived").assertIsDisplayed()
        composeRule.onNodeWithText("Expense categories").assertIsDisplayed()
        composeRule.onNodeWithText("Groceries").assertIsDisplayed()
        composeRule.onNodeWithText("Income categories").assertIsDisplayed()
        composeRule.onNodeWithText("Salary").assertIsDisplayed()
        composeRule.onNodeWithTag("add_category_button").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w412dp-h915dp")
    fun arabicCategoriesContent_rendersLocalizedTextAndRtl() {
        val categories = listOf(
            CategoryUiModel(id = "c1", name = "بقالة", type = CategoryType.EXPENSE, isArchived = false),
            CategoryUiModel(id = "c2", name = "راتب", type = CategoryType.INCOME, isArchived = false)
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    CategoriesContent(
                        uiState = CategoriesUiState(
                            categories = categories,
                            filter = CategoriesFilter.ACTIVE,
                            isLoading = false,
                            hasObservedCategories = true
                        ),
                        onBack = {},
                        onFilterChanged = {},
                        onAddCategory = {},
                        onRenameCategory = {},
                        onArchiveCategory = {},
                        onRestoreCategory = {},
                        onRetryObservation = {},
                        onDismissMutationError = {},
                        onDismissObservationError = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("التصنيفات").assertIsDisplayed()
        composeRule.onNodeWithText("نشطة").assertIsDisplayed()
        composeRule.onNodeWithText("مؤرشفة").assertIsDisplayed()
        composeRule.onNodeWithText("فئات المصروفات").assertIsDisplayed()
        composeRule.onNodeWithText("بقالة").assertIsDisplayed()
        composeRule.onNodeWithText("فئات الدخل").assertIsDisplayed()
        composeRule.onNodeWithText("راتب").assertIsDisplayed()
        composeRule.onNodeWithTag("add_category_button").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w412dp-h915dp")
    fun archiveDialog_rendersLocalizedPromptAndTriggersAction() {
        val category = CategoryUiModel(id = "c1", name = "Groceries", type = CategoryType.EXPENSE, isArchived = false)
        var archiveTriggered = false

        composeRule.setContent {
            ExpenseTrackerTheme {
                ArchiveCategoryDialog(
                    category = category,
                    uiState = CategoriesUiState(),
                    onArchive = { id, onSuccess ->
                        assertEquals("c1", id)
                        archiveTriggered = true
                        onSuccess()
                    },
                    onDismissMutationError = {},
                    onDismiss = {},
                    onArchived = {}
                )
            }
        }

        composeRule.onNodeWithText("Archive category?").assertIsDisplayed()
        composeRule.onNodeWithTag("category_archive_confirm_button").performClick()
        assertTrue(archiveTriggered)
    }

    @Test
    @Config(qualifiers = "en-w412dp-h915dp")
    fun restoreDialog_rendersLocalizedPromptAndTriggersAction() {
        val category = CategoryUiModel(id = "c1", name = "Groceries", type = CategoryType.EXPENSE, isArchived = true)
        var restoreTriggered = false

        composeRule.setContent {
            ExpenseTrackerTheme {
                RestoreCategoryDialog(
                    category = category,
                    uiState = CategoriesUiState(),
                    onRestore = { id, onSuccess ->
                        assertEquals("c1", id)
                        restoreTriggered = true
                        onSuccess()
                    },
                    onDismissMutationError = {},
                    onDismiss = {},
                    onRestored = {}
                )
            }
        }

        composeRule.onNodeWithText("Restore category?").assertIsDisplayed()
        composeRule.onNodeWithTag("category_restore_confirm_button").performClick()
        assertTrue(restoreTriggered)
    }

    @Test
    @Config(qualifiers = "ar-w412dp-h915dp")
    fun arabicCategoriesContent_localizesStarterCategoriesAndPreservesCustomNames() {
        val categories = listOf(
            CategoryUiModel(
                id = StarterCategoryDefinitions.EXPENSE_FOOD_ID,
                name = "Food & Dining",
                type = CategoryType.EXPENSE,
                isArchived = false
            ),
            CategoryUiModel(
                id = StarterCategoryDefinitions.EXPENSE_FEES_ID,
                name = "Fees & Charges",
                type = CategoryType.EXPENSE,
                isArchived = false
            ),
            CategoryUiModel(
                id = "custom-1",
                name = "Coffee Club",
                type = CategoryType.EXPENSE,
                isArchived = false
            ),
            CategoryUiModel(
                id = StarterCategoryDefinitions.INCOME_SALARY_ID,
                name = "My Custom Pay",
                type = CategoryType.INCOME,
                isArchived = false
            )
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    CategoriesContent(
                        uiState = CategoriesUiState(
                            categories = categories,
                            filter = CategoriesFilter.ACTIVE,
                            isLoading = false,
                            hasObservedCategories = true
                        ),
                        onBack = {},
                        onFilterChanged = {},
                        onAddCategory = {},
                        onRenameCategory = {},
                        onArchiveCategory = {},
                        onRestoreCategory = {},
                        onRetryObservation = {},
                        onDismissMutationError = {},
                        onDismissObservationError = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("الطعام والمطاعم").assertIsDisplayed()
        composeRule.onNodeWithText("الرسوم والمصاريف").assertIsDisplayed()
        composeRule.onNodeWithText("Food & Dining").assertDoesNotExist()
        composeRule.onNodeWithText("Fees & Charges").assertDoesNotExist()
        composeRule.onNodeWithText("Coffee Club").assertIsDisplayed()
        composeRule.onNodeWithText("My Custom Pay").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w412dp-h915dp")
    fun arabicArchiveDialog_usesLocalizedStarterCategoryName() {
        val fees = CategoryUiModel(
            id = StarterCategoryDefinitions.EXPENSE_FEES_ID,
            name = "Fees & Charges",
            type = CategoryType.EXPENSE,
            isArchived = false
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ArchiveCategoryDialog(
                        category = fees,
                        uiState = CategoriesUiState(),
                        onArchive = { _, onSuccess -> onSuccess() },
                        onDismissMutationError = {},
                        onDismiss = {},
                        onArchived = {}
                    )
                }
            }
        }

        val expected = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
            .getString(com.ward.expensetracker.R.string.categories_dialog_archive_message, "الرسوم والمصاريف")
        composeRule.onNodeWithText(expected).assertIsDisplayed()
        assertTrue("Expected localized starter name in archive message: $expected", expected.contains("الرسوم والمصاريف"))
    }

    @Test
    @Config(qualifiers = "ar-w412dp-h915dp")
    fun arabicRestoreDialog_usesLocalizedStarterCategoryName() {
        val fees = CategoryUiModel(
            id = StarterCategoryDefinitions.EXPENSE_FEES_ID,
            name = "Fees & Charges",
            type = CategoryType.EXPENSE,
            isArchived = true
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                RestoreCategoryDialog(
                    category = fees,
                    uiState = CategoriesUiState(),
                    onRestore = { _, onSuccess -> onSuccess() },
                    onDismissMutationError = {},
                    onDismiss = {},
                    onRestored = {}
                )
            }
        }

        val expected = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
            .getString(com.ward.expensetracker.R.string.categories_dialog_restore_message, "الرسوم والمصاريف")
        composeRule.onNodeWithText(expected).assertIsDisplayed()
        assertTrue("Expected localized starter name in restore message: $expected", expected.contains("الرسوم والمصاريف"))
    }

    @Test
    // Omit explicit w/h qualifiers: Robolectric hits an AlertDialog+OutlinedTextField idling loop with -w412dp-h915dp.
    @Config(qualifiers = "ar")
    fun arabicRenameDialog_prefillsLocalizedStarterNameAndSkipsOverwriteOnNoOpSave() {
        val fees = CategoryUiModel(
            id = StarterCategoryDefinitions.EXPENSE_FEES_ID,
            name = "Fees & Charges",
            type = CategoryType.EXPENSE,
            isArchived = false
        )
        var updateCalls = 0
        var updatedCalled = false

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    RenameCategoryDialog(
                        category = fees,
                        uiState = CategoriesUiState(),
                        onUpdateName = { _, _, onSuccess ->
                            updateCalls++
                            onSuccess()
                        },
                        onDismissMutationError = {},
                        onDismiss = {},
                        onUpdated = { updatedCalled = true }
                    )
                }
            }
        }

        composeRule.onNodeWithText("الرسوم والمصاريف").assertIsDisplayed()
        composeRule.onNodeWithTag("category_rename_confirm_button").performClick()
        assertEquals(0, updateCalls)
        assertTrue(updatedCalled)
    }
}
