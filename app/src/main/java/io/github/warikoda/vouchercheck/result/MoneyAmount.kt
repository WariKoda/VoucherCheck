package io.github.warikoda.vouchercheck.result

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

data class MoneyAmount(val cents: Long) {
    val currency: String get() = "EUR"

    fun format(locale: Locale = Locale.getDefault()): String =
        NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance(this@MoneyAmount.currency)
        }.format(BigDecimal.valueOf(cents, 2))
}
