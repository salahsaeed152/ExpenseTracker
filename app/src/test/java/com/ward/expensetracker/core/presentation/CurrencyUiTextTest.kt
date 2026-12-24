package com.ward.expensetracker.core.presentation

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.ward.expensetracker.R
import com.ward.expensetracker.domain.model.Currency
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CurrencyUiTextTest {

    private fun localizedContext(language: String): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(base.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(language))
        }
        return base.createConfigurationContext(config)
    }

    @Test
    fun currencyNameRes_mapsAllSupportedCurrenciesToDistinctLocalizedStrings() {
        val mapped = Currency.entries.map { it.nameRes() }
        assertEquals(Currency.entries.size, mapped.toSet().size)
        assertEquals(R.string.currency_egp_name, Currency.EGP.nameRes())
        assertEquals(R.string.currency_sar_name, Currency.SAR.nameRes())
        assertEquals(R.string.currency_usd_name, Currency.USD.nameRes())

        val enContext = localizedContext("en")
        val arContext = localizedContext("ar")

        assertEquals("Egyptian Pound", enContext.getString(Currency.EGP.nameRes()))
        assertEquals("Saudi Riyal", enContext.getString(Currency.SAR.nameRes()))
        assertEquals("US Dollar", enContext.getString(Currency.USD.nameRes()))

        assertEquals("الجنيه المصري", arContext.getString(Currency.EGP.nameRes()))
        assertEquals("الريال السعودي", arContext.getString(Currency.SAR.nameRes()))
        assertEquals("الدولار الأمريكي", arContext.getString(Currency.USD.nameRes()))
    }

    @Test
    fun formatCurrencyNameWithCode_preservesLatinIsoCodeInEnglishAndArabic() {
        val enContext = localizedContext("en")
        val arContext = localizedContext("ar")

        assertEquals("Egyptian Pound (EGP)", formatCurrencyNameWithCode(enContext, Currency.EGP))
        assertEquals("Saudi Riyal (SAR)", formatCurrencyNameWithCode(enContext, Currency.SAR))
        assertEquals("US Dollar (USD)", formatCurrencyNameWithCode(enContext, Currency.USD))

        assertEquals("الجنيه المصري (EGP)", formatCurrencyNameWithCode(arContext, Currency.EGP))
        assertEquals("الريال السعودي (SAR)", formatCurrencyNameWithCode(arContext, Currency.SAR))
        assertEquals("الدولار الأمريكي (USD)", formatCurrencyNameWithCode(arContext, Currency.USD))

        assertEquals("EGP", Currency.EGP.code)
        assertEquals("SAR", Currency.SAR.code)
        assertEquals("USD", Currency.USD.code)
    }

    @Test
    fun unknownCurrencyCodes_useSafeFallbackWithoutCrashing() {
        val enContext = localizedContext("en")
        val arContext = localizedContext("ar")

        assertNull(currencyNameResOrNull("EUR"))
        assertNull(currencyNameResOrNull("XYZ"))

        assertEquals(R.string.currency_egp_name, currencyNameResOrNull("egp"))
        assertEquals("EUR", resolveCurrencyName(enContext, "EUR"))
        assertEquals("EUR", resolveCurrencyName(arContext, "EUR"))
        assertEquals("XYZ", formatCurrencyNameWithCode(enContext, "XYZ"))
        assertEquals("XYZ", formatCurrencyNameWithCode(arContext, "XYZ"))
    }
}
