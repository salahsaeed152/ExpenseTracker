package com.ward.expensetracker.feature.settings.data.locale

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction over AndroidX AppCompat per-app locale APIs so language mapping
 * and empty-locale fallback logic can be unit tested on the JVM.
 */
interface AppLocaleGateway {
    fun getApplicationLocaleTags(): String
    fun setApplicationLocaleTags(languageTags: String)
    fun getDeviceLocaleTag(): String
}

@Singleton
class AndroidAppLocaleGateway @Inject constructor() : AppLocaleGateway {
    override fun getApplicationLocaleTags(): String =
        AppCompatDelegate.getApplicationLocales().toLanguageTags()

    override fun setApplicationLocaleTags(languageTags: String) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageTags))
    }

    override fun getDeviceLocaleTag(): String =
        LocaleListCompat.getDefault().get(0)?.toLanguageTag().orEmpty()
}

/**
 * Single point of control for reading and updating the application locale via
 * [AppCompatDelegate], avoiding duplicate language storage in DataStore.
 */
@Singleton
class AppLanguageController @Inject constructor(
    private val gateway: AppLocaleGateway
) {
    fun getActiveLanguage(): AppLanguage = AppLanguage.resolveFromTags(
        appLocaleTags = gateway.getApplicationLocaleTags(),
        deviceLocaleTag = gateway.getDeviceLocaleTag()
    )

    fun setLanguage(language: AppLanguage) {
        gateway.setApplicationLocaleTags(language.languageTag)
    }
}
