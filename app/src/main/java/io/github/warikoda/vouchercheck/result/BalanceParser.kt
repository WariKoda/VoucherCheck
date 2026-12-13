package io.github.warikoda.vouchercheck.result

import io.github.warikoda.vouchercheck.card.CardData
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

object BalanceParser {
    private val euroPrefix = Regex("^(?:EUR|€)\\s*", RegexOption.IGNORE_CASE)
    private val euroSuffix = Regex("\\s*(?:EUR|€)$", RegexOption.IGNORE_CASE)
    private val germanAmount = Regex("([0-9]{1,3}(?:\\.[0-9]{3})+|[0-9]+),([0-9]{2})")
    private val decimalAmount = Regex("([0-9]+)\\.([0-9]{2})")
    private val germanDate = DateTimeFormatter.ofPattern("dd.MM.uuuu", Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)
    private val germanDatePattern = Regex("[0-9]{2}\\.[0-9]{2}\\.[0-9]{4}")
    private val isoDatePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")

    fun parse(card: CardData, balance: String, status: String? = null, expiry: String? = null): BalanceResult {
        val amount = parseAmount(balance)
        return BalanceResult(
            card.providerId, card.maskedNumber, amount, status?.let(::parseStatus),
            expiry?.let(::parseExpiry), balance.takeIf { amount == null }, CardFingerprint.of(card),
        )
    }

    fun parseAmount(raw: String): MoneyAmount? {
        val value = stripLabel(raw, "Restguthaben", "Verbleibendes Guthaben", "Guthaben")
        val prefix = euroPrefix.find(value)
        val digits = if (prefix != null) value.removeRange(prefix.range) else euroSuffix.replace(value, "")
        val match = germanAmount.matchEntire(digits) ?: decimalAmount.matchEntire(digits) ?: return null
        val (whole, fraction) = match.destructured
        return (whole.replace(".", "") + fraction).toLongOrNull()?.let(::MoneyAmount)
    }

    fun parseExpiry(raw: String): LocalDate? {
        val value = stripLabel(raw, "Gültig bis", "Ablaufdatum")
        val formatter = when {
            germanDatePattern.matches(value) -> germanDate
            isoDatePattern.matches(value) -> DateTimeFormatter.ISO_LOCAL_DATE
            else -> return null
        }
        return try {
            LocalDate.parse(value, formatter)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun parseStatus(raw: String): CardStatus = when (stripLabel(raw, "Status", "Kartenstatus").lowercase(Locale.ROOT)) {
        "aktiv", "active" -> CardStatus.ACTIVE
        "inaktiv", "inactive" -> CardStatus.INACTIVE
        "leer", "empty" -> CardStatus.EMPTY
        "abgelaufen", "expired" -> CardStatus.EXPIRED
        "gesperrt", "blocked" -> CardStatus.BLOCKED
        else -> CardStatus.UNKNOWN(raw)
    }

    private fun stripLabel(raw: String, vararg labels: String): String {
        val value = raw.replace('\u00a0', ' ').replace('\u202f', ' ').trim()
        val colon = value.indexOf(':')
        return if (colon >= 0 && labels.any { it.equals(value.take(colon).trim(), ignoreCase = true) }) {
            value.drop(colon + 1).trim()
        } else value
    }
}
