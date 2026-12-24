package com.ward.expensetracker.feature.settings.domain.model

import com.ward.expensetracker.domain.model.Currency
import org.junit.Assert.assertEquals
import org.junit.Test

class AppPreferencesTest {

    @Test
    fun defaultsAreEnglishSystemThemeAndEgpCurrency() {
        val preferences = AppPreferences()

        assertEquals(AppLanguage.ENGLISH, preferences.language)
        assertEquals(AppThemeMode.SYSTEM, preferences.themeMode)
        assertEquals(Currency.EGP, preferences.defaultCurrency)
    }

    @Test
    fun resolvesLanguageTagCorrectly() {
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromLanguageTag("ar"))
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromLanguageTag("ar-EG"))
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromLanguageTag("AR_SA"))
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromLanguageTag("ar-EG,en-US"))

        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("en"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("en-US"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("EN_GB"))

        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("fr-FR"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag(""))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag(null))
    }

    @Test
    fun resolveFromTagsPrefersAppLocaleOverDeviceLocale() {
        assertEquals(
            AppLanguage.ARABIC,
            AppLanguage.resolveFromTags(appLocaleTags = "ar", deviceLocaleTag = "en-US")
        )
        assertEquals(
            AppLanguage.ENGLISH,
            AppLanguage.resolveFromTags(appLocaleTags = "en", deviceLocaleTag = "ar-EG")
        )
    }

    @Test
    fun resolveFromTagsFallsBackToDeviceLocaleWhenAppLocaleEmpty() {
        assertEquals(
            AppLanguage.ARABIC,
            AppLanguage.resolveFromTags(appLocaleTags = "", deviceLocaleTag = "ar-EG")
        )
        assertEquals(
            AppLanguage.ENGLISH,
            AppLanguage.resolveFromTags(appLocaleTags = "   ", deviceLocaleTag = "fr-FR")
        )
        assertEquals(
            AppLanguage.ENGLISH,
            AppLanguage.resolveFromTags(appLocaleTags = null, deviceLocaleTag = null)
        )
    }

    @Test
    fun themeModeStorageValuesFallbackSafelyToSystem() {
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue("SYSTEM"))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromStorageValue("LIGHT"))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromStorageValue("DARK"))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue(null))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue(""))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageValue("UNKNOWN"))
    }
}
