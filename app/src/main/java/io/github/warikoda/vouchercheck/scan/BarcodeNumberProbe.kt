// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.scan

import io.github.warikoda.vouchercheck.card.BarcodeParser
import io.github.warikoda.vouchercheck.card.CardMasker
import io.github.warikoda.vouchercheck.card.CardValidationReason
import io.github.warikoda.vouchercheck.card.CardValidationResult
import io.github.warikoda.vouchercheck.provider.ProviderConfig

/** A card number accepted by `BarcodeParser` for one provider. Never prints its digits. */
class ProbedNumber(val part1: String, val part2: String?) {
    val number: String get() = part1 + part2.orEmpty()
    val maskedNumber: String get() = CardMasker.mask(number)

    override fun toString(): String = "ProbedNumber($maskedNumber)"
}

sealed interface NumberProbeResult {
    class Valid(val number: ProbedNumber) : NumberProbeResult {
        override fun toString(): String = "Valid($number)"
    }

    data class Invalid(val reason: CardValidationReason) : NumberProbeResult
}

/**
 * Checks a raw barcode payload or typed number against a provider without a real PIN.
 *
 * `BarcodeParser.parse` reports `MISSING_PIN` for providers that need a PIN when none is passed, so
 * the number alone cannot be validated through it. A placeholder PIN of the right length lets the
 * parser validate the number; the placeholder is dropped here and never reaches callers.
 */
object BarcodeNumberProbe {
    fun probe(provider: ProviderConfig, raw: String): NumberProbeResult {
        val placeholderPin = provider.pinLength?.let { "0".repeat(it) }
        return when (val result = BarcodeParser.parse(provider.id, raw, placeholderPin)) {
            is CardValidationResult.Valid -> NumberProbeResult.Valid(ProbedNumber(result.card.part1, result.card.part2))
            is CardValidationResult.Invalid -> NumberProbeResult.Invalid(result.reason)
        }
    }

    fun isValid(provider: ProviderConfig, raw: String): Boolean = probe(provider, raw) is NumberProbeResult.Valid
}
