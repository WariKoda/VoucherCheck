package io.github.warikoda.vouchercheck.card

object CardMasker {
    fun mask(number: String): String = if (number.length > 4) "•••• ${number.takeLast(4)}" else "••••"
}
