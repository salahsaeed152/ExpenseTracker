package com.ward.expensetracker.feature.settings.domain.model

import com.ward.expensetracker.domain.model.Currency
import java.util.Locale

enum class AppLanguage(val languageTag: String) {
    ENGLISH("en"),
    ARABIC("ar");

    companion object {
        fun fromLanguageTag(tag: String?): AppLanguage {
            val normalized = tag
                ?.trim()
                ?.substringBefore(',')
                ?.lowercase(Locale.ROOT)
                .orEmpty()
            return when {
                normalized == "ar" || normalized.startsWith("ar-") || normalized.startsWith("ar_") -> ARABIC
                normalized == "en" || normalized.startsWith("en-") || normalized.startsWith("en_") -> ENGLISH
                else -> ENGLISH
            }
        }

        fun resolveFromTags(appLocaleTags: String?, deviceLocaleTag: String?): AppLanguage {
            val effectiveTag = appLocaleTags?.takeIf { it.isNotBlank() } ?: deviceLocaleTag
            return fromLanguageTag(effectiveTag)
        }
    }
}

enum class AppThemeMode(val storageValue: String) {
    SYSTEM("SYSTEM"),
    LIGHT("LIGHT"),
    DARK("DARK");

    companion object {
        fun fromStorageValue(value: String?): AppThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

data class AppPreferences(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val defaultCurrency: Currency = Currency.EGP
)
