package io.github.warikoda.vouchercheck.card

sealed interface NumberFormat {
    val partCount: Int get() = 1

    data class Gs1OrPlain(val aiSerialLengths: Map<String, Int>, val epayNumberLength: Int? = null) : NumberFormat
    data class FixedPrefixSplit(val prefix: String, val firstLength: Int) : NumberFormat {
        override val partCount get() = 2
        val secondLength get() = 14
    }
    data class Digits(val lengths: Set<Int>) : NumberFormat
    data class FreeText(val lengths: IntRange) : NumberFormat
}
