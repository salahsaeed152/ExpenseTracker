package com.ward.expensetracker.core.presentation

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.ward.expensetracker.R
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import java.time.Instant
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CategoryUiTextTest {

    private fun localizedContext(language: String): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(base.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(language))
        }
        return base.createConfigurationContext(config)
    }

    @Test
    fun starterCategoryLabelRes_resolvesAllElevenStarterCategoriesInEnglishAndArabic() {
        val enContext = localizedContext("en")
        val arContext = localizedContext("ar")

        val expectedArabic = mapOf(
            StarterCategoryDefinitions.EXPENSE_FOOD_ID to "الطعام والمطاعم",
            StarterCategoryDefinitions.EXPENSE_GROCERIES_ID to "البقالة",
            StarterCategoryDefinitions.EXPENSE_TRANSPORT_ID to "المواصلات",
            StarterCategoryDefinitions.EXPENSE_BILLS_ID to "الفواتير والخدمات",
            StarterCategoryDefinitions.EXPENSE_HEALTH_ID to "الصحة",
            StarterCategoryDefinitions.EXPENSE_SHOPPING_ID to "التسوق",
            StarterCategoryDefinitions.EXPENSE_FEES_ID to "الرسوم والمصاريف",
            StarterCategoryDefinitions.EXPENSE_OTHER_ID to "أخرى",
            StarterCategoryDefinitions.INCOME_SALARY_ID to "الراتب",
            StarterCategoryDefinitions.INCOME_FREELANCE_ID to "العمل الحر",
            StarterCategoryDefinitions.INCOME_OTHER_ID to "أخرى"
        )

        assertEquals(11, StarterCategoryDefinitions.ALL.size)
        val resolvedResIds = mutableSetOf<Int>()

        for (starter in StarterCategoryDefinitions.ALL) {
            val resId = starterCategoryLabelRes(starter.id, starter.name)
            assertNotNull("Expected resource for ${starter.id}", resId)
            resolvedResIds += resId!!
            assertEquals(starter.name, enContext.getString(resId))
            assertEquals(expectedArabic.getValue(starter.id), arContext.getString(resId))
        }

        assertEquals(11, resolvedResIds.size)
    }

    @Test
    fun starterCategoryLabelRes_usesDistinctResourcesForExpenseOtherAndIncomeOther() {
        val expenseOtherRes = starterCategoryLabelRes(StarterCategoryDefinitions.EXPENSE_OTHER_ID, "Other")
        val incomeOtherRes = starterCategoryLabelRes(StarterCategoryDefinitions.INCOME_OTHER_ID, "Other")

        assertEquals(R.string.category_expense_other, expenseOtherRes)
        assertEquals(R.string.category_income_other, incomeOtherRes)
        assertNotEquals(expenseOtherRes, incomeOtherRes)
    }

    @Test
    fun customUuidCategoryWithStarterName_doesNotResolveToStarterResource() {
        val customId = "9f11a4f6-89c4-4c6e-a3a0-0f0c2e18b111"
        assertNull(starterCategoryLabelRes(customId, "Health"))
    }

    @Test
    fun renamedStarterCategory_doesNotResolveToStarterResource() {
        assertNull(
            starterCategoryLabelRes(
                StarterCategoryDefinitions.EXPENSE_HEALTH_ID,
                "Medical & Wellness"
            )
        )
    }

    @Test
    fun archivedStarterCategory_stillResolvesWhenIdAndCanonicalNameMatch() {
        val now = Instant.parse("2026-04-01T10:00:00Z")
        val archivedStarter = Category(
            id = StarterCategoryDefinitions.EXPENSE_FOOD_ID,
            name = "Food & Dining",
            type = CategoryType.EXPENSE,
            createdAt = now,
            updatedAt = now.plusSeconds(60),
            archivedAt = now.plusSeconds(60)
        )

        val resId = starterCategoryLabelRes(archivedStarter.id, archivedStarter.name)
        assertEquals(R.string.category_expense_food, resId)
        assertEquals("الطعام والمطاعم", localizedContext("ar").getString(resId!!))
    }

    @Test
    fun nullCategoryId_returnsNullResource() {
        assertNull(starterCategoryLabelRes(null, "Health"))
        assertNull(starterCategoryLabelRes(null, "Custom"))
    }
}
