package com.ward.expensetracker.domain.model

enum class Currency(
    val code: String,
    val minorUnitDigits: Int
) {
    EGP("EGP", 2),
    SAR("SAR", 2),
    USD("USD", 2)
}
