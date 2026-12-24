package com.ward.expensetracker.core.presentation

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.Money
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocaleFormatSupportTest {

    private val arabicLocale = Locale.forLanguageTag("ar")
    private val englishLocale = Locale.forLanguageTag("en")

    @Test
    fun resolveEffectiveDisplayLocale_attachesArabNumberingOnlyForArabicWithoutMutatingInput() {
        val originalArabic = Locale.forLanguageTag("ar")
        val resolvedArabic = resolveEffectiveDisplayLocale(originalArabic)
        assertEquals("", originalArabic.getUnicodeLocaleType("nu").orEmpty())
        assertEquals("arab", resolvedArabic.getUnicodeLocaleType("nu"))

        val originalEgyptianArabic = Locale.forLanguageTag("ar-EG")
        val resolvedEgyptianArabic = resolveEffectiveDisplayLocale(originalEgyptianArabic)
        assertEquals("EG", resolvedEgyptianArabic.country)
        assertEquals("arab", resolvedEgyptianArabic.getUnicodeLocaleType("nu"))

        val originalEnglish = Locale.forLanguageTag("en")
        val resolvedEnglish = resolveEffectiveDisplayLocale(originalEnglish)
        assertEquals(originalEnglish, resolvedEnglish)
        assertEquals("", resolvedEnglish.getUnicodeLocaleType("nu").orEmpty())
    }

    @Test
    fun decimalFormatSymbolsAndDecimalStyle_useExplicitArabicAndEnglishCodePoints() {
        val arSymbols = decimalFormatSymbolsForLocale(arabicLocale)
        assertEquals('\u0660', arSymbols.zeroDigit)
        assertEquals('\u066B', arSymbols.decimalSeparator)
        assertEquals('\u066C', arSymbols.groupingSeparator)
        assertEquals('-', arSymbols.minusSign)

        val enSymbols = decimalFormatSymbolsForLocale(englishLocale)
        assertEquals('0', enSymbols.zeroDigit)
        assertEquals('.', enSymbols.decimalSeparator)
        assertEquals(',', enSymbols.groupingSeparator)
        assertEquals('-', enSymbols.minusSign)

        val arStyle = dateTimeDecimalStyleForLocale(arabicLocale)
        assertEquals('\u0660', arStyle.zeroDigit)
        assertEquals('\u066B', arStyle.decimalSeparator)

        val enStyle = dateTimeDecimalStyleForLocale(englishLocale)
        assertEquals('0', enStyle.zeroDigit)
        assertEquals('.', enStyle.decimalSeparator)
    }

    @Test
    fun moneyFormatter_arabicUsesArabicIndicDigitsSeparatorsAndLatinCurrencyCodes() {
        assertEquals(
            "\u0661\u066C\u0662\u0665\u0660\u066B\u0665\u0660 EGP",
            MoneyFormatter.format(Money(125_050L, Currency.EGP), arabicLocale)
        )
        assertEquals(
            "-\u0661\u066C\u0660\u0660\u0660\u066B\u0660\u0660 SAR",
            MoneyFormatter.format(Money(-100_000L, Currency.SAR), arabicLocale)
        )
        assertEquals(
            "+\u0661\u066C\u0662\u0665\u0660\u066B\u0665\u0660 SAR",
            MoneyFormatter.format(Money(125_050L, Currency.SAR), arabicLocale, prefix = "+")
        )
        assertEquals(
            "\u0660\u066B\u0660\u0660 USD",
            MoneyFormatter.format(Money(0L, Currency.USD), arabicLocale)
        )

        val allDigitsFormatted = MoneyFormatter.format(
            Money(123_456_789_0L, Currency.EGP),
            arabicLocale
        )
        val numericPortion = allDigitsFormatted.substringBefore(" EGP")
        assertFalse(
            "Arabic numeric portion must not contain Western ASCII digits: $numericPortion",
            numericPortion.any { it in '0'..'9' }
        )
        assertTrue(allDigitsFormatted.endsWith(" EGP"))
        assertEquals(
            "\u0661\u0662\u066C\u0663\u0664\u0665\u066C\u0666\u0667\u0668\u066B\u0669\u0660 EGP",
            allDigitsFormatted
        )
    }

    @Test
    fun moneyFormatter_englishAndBackwardCompatibleDefaultPreserveWesternFormatting() {
        assertEquals(
            "1,250.50 EGP",
            MoneyFormatter.format(Money(125_050L, Currency.EGP), englishLocale)
        )
        assertEquals(
            "-1,000.00 SAR",
            MoneyFormatter.format(Money(-100_000L, Currency.SAR), englishLocale)
        )
        assertEquals(
            "+1,250.50 SAR",
            MoneyFormatter.format(Money(125_050L, Currency.SAR), englishLocale, prefix = "+")
        )
        assertEquals(
            "0.00 USD",
            MoneyFormatter.format(Money(0L, Currency.USD), englishLocale)
        )

        val previousDefault = Locale.getDefault()
        try {
            Locale.setDefault(arabicLocale)
            assertEquals("1,250.50 EGP", MoneyFormatter.format(Money(125_050L, Currency.EGP)))
            assertEquals("-1,000.00 SAR", MoneyFormatter.format(Money(100_000L, Currency.SAR), prefix = "-"))
        } finally {
            Locale.setDefault(previousDefault)
        }
    }

    @Test
    fun formatExchangeRate_trimsTrailingZerosOmitsIntegerDecimalsAndAvoidsScientificNotation() {
        assertEquals("\u0664\u0669\u066B\u0665", formatExchangeRate(BigDecimal("49.50"), arabicLocale))
        assertEquals("49.5", formatExchangeRate(BigDecimal("49.50"), englishLocale))

        assertEquals("\u0664\u0669", formatExchangeRate(BigDecimal("49.00"), arabicLocale))
        assertEquals("49", formatExchangeRate(BigDecimal("49.00"), englishLocale))

        assertEquals(
            "\u0661\u066C\u0660\u0660\u0660",
            formatExchangeRate(BigDecimal("1000.00"), arabicLocale)
        )
        assertEquals("1,000", formatExchangeRate(BigDecimal("1000.00"), englishLocale))

        val tinyEn = formatExchangeRate(BigDecimal("1E-8"), englishLocale)
        val tinyAr = formatExchangeRate(BigDecimal("1E-8"), arabicLocale)
        assertEquals("0.00000001", tinyEn)
        assertEquals("\u0660\u066B\u0660\u0660\u0660\u0660\u0660\u0660\u0660\u0661", tinyAr)
        assertFalse(tinyEn.contains('E', ignoreCase = true))
        assertFalse(tinyAr.contains('E', ignoreCase = true))
    }

    @Test
    fun formatWholeNumber_andDisplayNumericText_localizeDigitsDeterministically() {
        assertEquals("\u0661", formatWholeNumber(1, arabicLocale))
        assertEquals("\u0662\u0665", formatWholeNumber(25, arabicLocale))
        assertEquals("\u0661\u066C\u0662\u0665\u0660", formatWholeNumber(1250, arabicLocale))

        assertEquals("1", formatWholeNumber(1, englishLocale))
        assertEquals("25", formatWholeNumber(25, englishLocale))
        assertEquals("1,250", formatWholeNumber(1250, englishLocale))

        assertEquals(
            "\u0661\u066C\u0662\u0663\u0664\u066B\u0665\u0666",
            formatDisplayNumericText("1,234.56", arabicLocale)
        )
        assertEquals("1,234.56", formatDisplayNumericText("1,234.56", englishLocale))
    }

    @Test
    fun localizedDateTimeFormatters_renderArabicMonthsAndArabicIndicDigitsAndRespectZone() {
        val fixedInstant = Instant.parse("2026-12-25T15:30:00Z")
        val utc = ZoneId.of("UTC")
        val cairo = ZoneId.of("Africa/Cairo")
        val previousDefault = Locale.getDefault()

        try {
            // Prove output is independent of JVM default locale
            Locale.setDefault(englishLocale)
            val arMediumDate = localizedDateFormatter(arabicLocale, utc).format(fixedInstant)
            val arLongDate = localizedDateFormatter(arabicLocale, utc, java.time.format.FormatStyle.LONG)
                .format(fixedInstant)
            val arLocalDate = localizedDateFormatter(arabicLocale, utc).format(LocalDate.of(2026, 12, 25))
            val arTime = localizedTimeFormatter(arabicLocale, utc).format(fixedInstant)
            val arDateTime = localizedDateTimeFormatter(arabicLocale, utc).format(fixedInstant)
            val arLongDateTime = localizedDateTimeFormatter(
                locale = arabicLocale,
                zoneId = utc,
                dateStyle = java.time.format.FormatStyle.LONG
            ).format(fixedInstant)

            assertTrue("Expected Arabic day in '$arMediumDate'", arMediumDate.contains("\u0662\u0665"))
            assertTrue("Expected Arabic month digits in '$arMediumDate'", arMediumDate.contains("\u0661\u0662"))
            assertTrue("Expected Arabic year in '$arMediumDate'", arMediumDate.contains("\u0662\u0660\u0662\u0666"))
            assertFalse("Arabic medium date must not contain Western digits: '$arMediumDate'", arMediumDate.any { it in '0'..'9' })
            assertEquals(arMediumDate, arLocalDate)

            assertTrue("Expected Arabic month name in '$arLongDate'", arLongDate.contains("ديسمبر"))
            assertTrue("Expected Arabic day in '$arLongDate'", arLongDate.contains("\u0662\u0665"))
            assertTrue("Expected Arabic year in '$arLongDate'", arLongDate.contains("\u0662\u0660\u0662\u0666"))
            assertFalse("Arabic long date must not contain Western digits: '$arLongDate'", arLongDate.any { it in '0'..'9' })

            assertTrue("Arabic time must contain Arabic-Indic digits: '$arTime'", arTime.any { it in '\u0660'..'\u0669' })
            assertFalse("Arabic time must not contain Western digits: '$arTime'", arTime.any { it in '0'..'9' })

            assertTrue("Arabic date-time must contain Arabic-Indic digits: '$arDateTime'", arDateTime.any { it in '\u0660'..'\u0669' })
            assertFalse("Arabic date-time must not contain Western digits: '$arDateTime'", arDateTime.any { it in '0'..'9' })
            assertTrue("Arabic long date-time must contain Arabic month: '$arLongDateTime'", arLongDateTime.contains("ديسمبر"))
            assertFalse("Arabic long date-time must not contain Western digits: '$arLongDateTime'", arLongDateTime.any { it in '0'..'9' })

            Locale.setDefault(arabicLocale)
            val enDate = localizedDateFormatter(englishLocale, utc).format(fixedInstant)
            val enLongDate = localizedDateFormatter(englishLocale, utc, java.time.format.FormatStyle.LONG)
                .format(fixedInstant)
            val enTime = localizedTimeFormatter(englishLocale, utc).format(fixedInstant)
            val enDateTime = localizedDateTimeFormatter(englishLocale, utc).format(fixedInstant)

            assertTrue("Expected English month name in '$enDate'", enDate.contains("Dec"))
            assertTrue("Expected English full month name in '$enLongDate'", enLongDate.contains("December"))
            assertTrue("Expected Western day in '$enDate'", enDate.contains("25"))
            assertTrue("Expected Western year in '$enDate'", enDate.contains("2026"))
            assertFalse("English date must not contain Arabic-Indic digits: '$enDate'", enDate.any { it in '\u0660'..'\u0669' })
            assertFalse("English time must not contain Arabic-Indic digits: '$enTime'", enTime.any { it in '\u0660'..'\u0669' })
            assertFalse("English date-time must not contain Arabic-Indic digits: '$enDateTime'", enDateTime.any { it in '\u0660'..'\u0669' })

            val boundaryInstant = Instant.parse("2026-12-25T23:30:00Z")
            val utcBoundaryDate = localizedDateFormatter(arabicLocale, utc).format(boundaryInstant)
            val cairoBoundaryDate = localizedDateFormatter(arabicLocale, cairo).format(boundaryInstant)
            assertTrue(utcBoundaryDate.contains("\u0662\u0665"))
            assertTrue(cairoBoundaryDate.contains("\u0662\u0666"))
        } finally {
            Locale.setDefault(previousDefault)
        }
    }
}
