package com.ward.expensetracker.feature.settings.data.locale

import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pure JVM tests for [AppLanguageController] mapping and fallback logic.
 * Does not exercise Android framework AppCompatDelegate persistence.
 */
class AppLanguageControllerTest {

    @Test
    fun setLanguageMapsEnglishAndArabicToExpectedTags() {
        val gateway = FakeAppLocaleGateway()
        val controller = AppLanguageController(gateway)

        controller.setLanguage(AppLanguage.ENGLISH)
        assertEquals("en", gateway.lastSetTags)

        controller.setLanguage(AppLanguage.ARABIC)
        assertEquals("ar", gateway.lastSetTags)
    }

    @Test
    fun getActiveLanguageReadsExplicitAppLocaleWhenPresent() {
        val gateway = FakeAppLocaleGateway(
            appLocaleTags = "ar",
            deviceLocale = "en-US"
        )
        val controller = AppLanguageController(gateway)

        assertEquals(AppLanguage.ARABIC, controller.getActiveLanguage())
    }

    @Test
    fun getActiveLanguageFallsBackToDeviceLocaleWhenAppLocaleIsEmpty() {
        val arabicDevice = FakeAppLocaleGateway(
            appLocaleTags = "",
            deviceLocale = "ar-EG"
        )
        assertEquals(AppLanguage.ARABIC, AppLanguageController(arabicDevice).getActiveLanguage())

        val englishDevice = FakeAppLocaleGateway(
            appLocaleTags = "",
            deviceLocale = "en-US"
        )
        assertEquals(AppLanguage.ENGLISH, AppLanguageController(englishDevice).getActiveLanguage())

        val unsupportedDevice = FakeAppLocaleGateway(
            appLocaleTags = "",
            deviceLocale = "de-DE"
        )
        assertEquals(AppLanguage.ENGLISH, AppLanguageController(unsupportedDevice).getActiveLanguage())
    }

    private class FakeAppLocaleGateway(
        var appLocaleTags: String = "",
        private val deviceLocale: String = "en-US"
    ) : AppLocaleGateway {
        var lastSetTags: String? = null

        override fun getApplicationLocaleTags(): String = appLocaleTags

        override fun setApplicationLocaleTags(languageTags: String) {
            lastSetTags = languageTags
            appLocaleTags = languageTags
        }

        override fun getDeviceLocaleTag(): String = deviceLocale
    }
}
