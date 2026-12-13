package io.github.warikoda.vouchercheck.card

import io.github.warikoda.vouchercheck.card.CardValidationReason.*
import io.github.warikoda.vouchercheck.card.CardValidationResult.Invalid
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.provider.ProviderRegistry

object BarcodeParser {
    private val serialHri = Regex("(?:\\(01\\)[0-9]{14})?\\(([0-9]{2})\\)([0-9]+)")
    private val splitHri = Regex("\\(01\\)([0-9]{14})\\(21\\)([0-9]{14})")

    fun formatPin(raw: String, length: Int = 4): String? =
        raw.trim().takeIf { it.length == length && it.all { digit -> digit in '0'..'9' } }

    fun parse(providerId: ProviderId, raw: String, pin: String? = null): CardValidationResult {
        val provider = ProviderRegistry[providerId]
        val format = provider.numberFormat
        val number = raw.filterNot { it.isWhitespace() || it == '\u001D' }
        if (number.isEmpty()) return Invalid(EMPTY_NUMBER)
        if (format !is NumberFormat.FreeText && number.any { it !in '0'..'9' && it != '(' && it != ')' }) {
            return Invalid(INVALID_CHARACTERS)
        }

        val parsed = when (format) {
            is NumberFormat.Gs1OrPlain -> parseSerial(providerId, number, format)
            is NumberFormat.FixedPrefixSplit -> parseSplit(providerId, number, format)
            is NumberFormat.Digits -> when {
                number.any { it !in '0'..'9' } -> Invalid(INVALID_CHARACTERS)
                number.length !in format.lengths -> Invalid(WRONG_LENGTH)
                else -> valid(providerId, number)
            }
            is NumberFormat.FreeText -> if (number.length in format.lengths) valid(providerId, number)
                else Invalid(WRONG_LENGTH)
        }
        if (parsed !is CardValidationResult.Valid) return parsed

        val pinLength = provider.pinLength
        if (pin == null) {
            return if (provider.requiresPin && providerId != ProviderId.LIDL) Invalid(MISSING_PIN) else parsed
        }
        if (pinLength == null) return Invalid(UNEXPECTED_PIN)
        val formattedPin = formatPin(pin, pinLength) ?: return Invalid(INVALID_PIN)
        return valid(providerId, parsed.card.part1, parsed.card.part2, formattedPin)
    }

    private fun parseSerial(id: ProviderId, number: String, format: NumberFormat.Gs1OrPlain): CardValidationResult {
        if (number.any { it == '(' || it == ')' }) {
            val match = serialHri.matchEntire(number) ?: return Invalid(INVALID_CHARACTERS)
            val (ai, serial) = match.destructured
            return validateSerial(id, ai, serial, format)
        }

        val lengths = format.aiSerialLengths.values
        if (number.length - 2 in lengths && format.aiSerialLengths[number.take(2)] == number.length - 2) {
            return valid(id, number.drop(2))
        }
        if (number.length in lengths) return valid(id, number)
        if (format.epayNumberLength != null && number.length == 18 + format.epayNumberLength) {
            return valid(id, number.drop(18))
        }
        if (number.startsWith("01") && number.length > 18) {
            return validateSerial(id, number.substring(16, 18), number.drop(18), format)
        }
        return Invalid(WRONG_LENGTH)
    }

    private fun validateSerial(id: ProviderId, ai: String, serial: String, format: NumberFormat.Gs1OrPlain):
        CardValidationResult {
        val length = format.aiSerialLengths[ai] ?: return Invalid(WRONG_PREFIX)
        return if (serial.length == length) valid(id, serial) else Invalid(WRONG_LENGTH)
    }

    private fun parseSplit(id: ProviderId, input: String, format: NumberFormat.FixedPrefixSplit): CardValidationResult {
        val number = if (input.any { it == '(' || it == ')' }) {
            val match = splitHri.matchEntire(input) ?: return Invalid(WRONG_PREFIX)
            val (gtin, serial) = match.destructured
            "01${gtin}21$serial"
        } else input

        val gs1Prefix = "010${format.prefix}"
        val partLength = format.firstLength + format.secondLength
        val gtinEnd = gs1Prefix.length + format.firstLength
        val parts = when (number.length) {
            gtinEnd + 2 + format.secondLength -> {
                if (!number.startsWith(gs1Prefix) || !number.startsWith("21", gtinEnd)) return Invalid(WRONG_PREFIX)
                number.substring(gs1Prefix.length, gtinEnd) + number.drop(gtinEnd + 2)
            }
            format.prefix.length + partLength -> {
                if (!number.startsWith(format.prefix)) return Invalid(WRONG_PREFIX)
                number.drop(format.prefix.length)
            }
            partLength -> number
            else -> return Invalid(WRONG_LENGTH)
        }
        return valid(id, parts.take(format.firstLength), parts.drop(format.firstLength))
    }

    private fun valid(id: ProviderId, part1: String, part2: String? = null, pin: String? = null) =
        CardValidationResult.Valid(CardData(id, part1, part2, pin))
}
