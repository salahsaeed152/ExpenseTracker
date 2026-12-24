package com.ward.expensetracker.core.presentation

/**
 * Wraps [text] in Unicode Left-to-Right Isolate (`\u2066` ... `\u2069`) so LTR tokens
 * such as signed financial amounts, currency codes, and exchange-rate formulas keep their
 * internal ordering inside RTL paragraphs.
 */
internal fun ltrIsolate(text: String): String = "\u2066$text\u2069"
