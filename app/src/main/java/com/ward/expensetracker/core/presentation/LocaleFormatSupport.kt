package com.ward.expensetracker.core.presentation

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale

internal const val ARABIC_ZERO_DIGIT: Char = '\u0660'
internal const val ARABIC_DECIMAL_SEPARATOR: Char = '\u066B'
internal const val ARABIC_GROUPING_SEPARATOR: Char = '\u066C'

internal fun isArabicLocale(locale: Locale): Boolean =
    locale.language.equals("ar", ignoreCase = true)

/**
 * Resolves a non-mutating display [Locale] from the selected app/platform [locale].
 * For Arabic, explicitly attaches the Unicode numbering extension `nu-arab`.
 * For English and other locales, preserves the original locale behavior.
 */
fun resolveEffectiveDisplayLocale(locale: Locale): Locale {
    if (!isArabicLocale(locale)) return locale
    return runCatching {
        Locale.Builder()
            .setLocale(locale)
            .setUnicodeLocaleKeyword("nu", "arab")
            .build()
    }.getOrElse {
        Locale.forLanguageTag("ar-u-nu-arab")
    }
}

/**
 * Deterministic [DecimalFormatSymbols] across Android API 24–37 and JVM/Robolectric tests,
 * avoiding reliance on bare `"ar"` ICU defaults that often select Western digits.
 */
fun decimalFormatSymbolsForLocale(locale: Locale): DecimalFormatSymbols {
    val effectiveLocale = resolveEffectiveDisplayLocale(locale)
    return if (isArabicLocale(effectiveLocale)) {
        DecimalFormatSymbols(effectiveLocale).apply {
            zeroDigit = ARABIC_ZERO_DIGIT
            decimalSeparator = ARABIC_DECIMAL_SEPARATOR
            groupingSeparator = ARABIC_GROUPING_SEPARATOR
            minusSign = '-'
        }
    } else {
        DecimalFormatSymbols(effectiveLocale).apply {
            zeroDigit = '0'
            decimalSeparator = '.'
            groupingSeparator = ','
            minusSign = '-'
        }
    }
}

/**
 * Deterministic [DecimalStyle] for `java.time.format.DateTimeFormatter`.
 */
fun dateTimeDecimalStyleForLocale(locale: Locale): DecimalStyle {
    val effectiveLocale = resolveEffectiveDisplayLocale(locale)
    val base = DecimalStyle.of(effectiveLocale)
    return if (isArabicLocale(effectiveLocale)) {
        base
            .withZeroDigit(ARABIC_ZERO_DIGIT)
            .withDecimalSeparator(ARABIC_DECIMAL_SEPARATOR)
            .withNegativeSign('-')
    } else {
        base
            .withZeroDigit('0')
            .withDecimalSeparator('.')
            .withNegativeSign('-')
    }
}

/**
 * Formats an exact [BigDecimal] without converting to Double/Float and without scientific notation.
 */
fun formatDecimalNumber(
    value: BigDecimal,
    locale: Locale,
    minFractionDigits: Int = 0,
    stripTrailingZeros: Boolean = false
): String {
    val normalized = if (stripTrailingZeros) {
        val stripped = value.stripTrailingZeros()
        if (stripped.scale() < 0) stripped.setScale(0, RoundingMode.UNNECESSARY) else stripped
    } else {
        value
    }
    val fractionDigits = maxOf(minFractionDigits, normalized.scale().coerceAtLeast(0))
    val formatter = DecimalFormat("#,##0", decimalFormatSymbolsForLocale(locale)).apply {
        isGroupingUsed = true
        minimumFractionDigits = minFractionDigits
        maximumFractionDigits = fractionDigits
        roundingMode = RoundingMode.UNNECESSARY
    }
    return formatter.format(normalized)
}

/**
 * Formats an exchange-rate [BigDecimal] cleanly: trims trailing decimal zeros, omits unnecessary
 * decimal separators on integer values, avoids scientific notation, and applies locale separators.
 */
fun formatExchangeRate(rate: BigDecimal, locale: Locale): String =
    formatDecimalNumber(
        value = rate,
        locale = locale,
        minFractionDigits = 0,
        stripTrailingZeros = true
    )

fun formatWholeNumber(
    value: Int,
    locale: Locale,
    useGrouping: Boolean = true
): String = formatWholeNumber(value.toLong(), locale, useGrouping)

fun formatWholeNumber(
    value: Long,
    locale: Locale,
    useGrouping: Boolean = true
): String {
    val pattern = if (useGrouping) "#,##0" else "0"
    val formatter = DecimalFormat(pattern, decimalFormatSymbolsForLocale(locale)).apply {
        isGroupingUsed = useGrouping
        maximumFractionDigits = 0
    }
    return formatter.format(value)
}

/**
 * Display-only helper converting ASCII digits and separators in numeric strings to the target
 * locale's presentation characters (Arabic-Indic digits + U+066B/U+066C for Arabic, ASCII for English).
 */
fun formatDisplayNumericText(text: String, locale: Locale): String {
    if (!isArabicLocale(locale)) return text
    return buildString(text.length) {
        for (ch in text) {
            when (ch) {
                in '0'..'9' -> append((ARABIC_ZERO_DIGIT.code + (ch - '0')).toChar())
                '.' -> append(ARABIC_DECIMAL_SEPARATOR)
                ',' -> append(ARABIC_GROUPING_SEPARATOR)
                else -> append(ch)
            }
        }
    }
}

fun localizedDateFormatter(
    locale: Locale,
    zoneId: ZoneId,
    style: FormatStyle = FormatStyle.MEDIUM
): DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(style)
    .withLocale(resolveEffectiveDisplayLocale(locale))
    .withDecimalStyle(dateTimeDecimalStyleForLocale(locale))
    .withZone(zoneId)

fun localizedTimeFormatter(
    locale: Locale,
    zoneId: ZoneId,
    style: FormatStyle = FormatStyle.SHORT
): DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(style)
    .withLocale(resolveEffectiveDisplayLocale(locale))
    .withDecimalStyle(dateTimeDecimalStyleForLocale(locale))
    .withZone(zoneId)

fun localizedDateTimeFormatter(
    locale: Locale,
    zoneId: ZoneId,
    dateStyle: FormatStyle = FormatStyle.MEDIUM,
    timeStyle: FormatStyle = FormatStyle.SHORT
): DateTimeFormatter = DateTimeFormatter.ofLocalizedDateTime(dateStyle, timeStyle)
    .withLocale(resolveEffectiveDisplayLocale(locale))
    .withDecimalStyle(dateTimeDecimalStyleForLocale(locale))
    .withZone(zoneId)
