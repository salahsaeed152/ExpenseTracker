package com.ward.expensetracker.core.presentation

import com.ward.expensetracker.feature.accounts.presentation.ui.ltrIsolate as accountLtrIsolate
import org.junit.Assert.assertEquals
import org.junit.Test

class BidiTextTest {

    @Test
    fun ltrIsolate_wrapsNegativeAmountsAcrossCurrencies() {
        assertEquals("\u2066-417,599.00 EGP\u2069", ltrIsolate("-417,599.00 EGP"))
        assertEquals("\u2066-1,000.00 SAR\u2069", ltrIsolate("-1,000.00 SAR"))
        assertEquals("\u2066-75.25 USD\u2069", ltrIsolate("-75.25 USD"))
    }

    @Test
    fun ltrIsolate_wrapsPositiveAmountsAcrossCurrencies() {
        assertEquals("\u2066+1,250.50 EGP\u2069", ltrIsolate("+1,250.50 EGP"))
        assertEquals("\u2066+500.00 SAR\u2069", ltrIsolate("+500.00 SAR"))
        assertEquals("\u2066+100.00 USD\u2069", ltrIsolate("+100.00 USD"))
    }

    @Test
    fun ltrIsolate_handlesEmptyString() {
        assertEquals("\u2066\u2069", ltrIsolate(""))
    }

    @Test
    fun accountUiTextLtrIsolate_delegatesConsistently() {
        val sample = "-1,000.00 SAR"
        assertEquals(ltrIsolate(sample), accountLtrIsolate(sample))
    }
}
