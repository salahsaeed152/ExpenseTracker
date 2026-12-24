package com.ward.expensetracker.feature.accounts.presentation.ui

import com.ward.expensetracker.R
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsMutationError
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsObservationError
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountUiTextTest {

    @Test
    fun accountTypeLabelRes_mapsEveryEnumEntryToDistinctStringResource() {
        val mapped = AccountType.entries.map { it.labelRes() }
        assertEquals(AccountType.entries.size, mapped.toSet().size)
        assertEquals(R.string.account_type_cash, AccountType.CASH.labelRes())
        assertEquals(R.string.account_type_bank, AccountType.BANK.labelRes())
        assertEquals(R.string.account_type_wallet, AccountType.WALLET.labelRes())
    }

    @Test
    fun accountsObservationErrorMessageRes_mapsExpectedResource() {
        assertEquals(R.string.accounts_error_load, AccountsObservationError.Unexpected.messageRes())
    }

    @Test
    fun accountsMutationErrorMessageRes_mapsExpectedResourcesAndOverride() {
        assertEquals(R.string.accounts_error_duplicate, AccountsMutationError.DuplicateAccount.messageRes())
        assertEquals(R.string.accounts_error_not_found, AccountsMutationError.AccountNotFound.messageRes())
        assertEquals(
            R.string.accounts_error_already_archived,
            AccountsMutationError.AccountAlreadyArchived.messageRes()
        )
        assertEquals(
            R.string.accounts_error_mutation_unexpected,
            AccountsMutationError.Unexpected.messageRes()
        )
        assertEquals(
            R.string.accounts_error_create_unexpected,
            AccountsMutationError.Unexpected.messageRes(
                unexpectedRes = R.string.accounts_error_create_unexpected
            )
        )
    }

    @Test
    fun ltrIsolate_wrapsTextWithUnicodeIsolates() {
        assertEquals("\u20661 USD = ? EGP\u2069", ltrIsolate("1 USD = ? EGP"))
        assertEquals("\u2066EGP 1,250.00\u2069", ltrIsolate("EGP 1,250.00"))
    }
}
