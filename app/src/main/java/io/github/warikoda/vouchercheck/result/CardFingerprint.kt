package io.github.warikoda.vouchercheck.result

import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.provider.ProviderId
import java.security.MessageDigest

/**
 * One-way identity of a card inside a session, used to spot the same card checked twice.
 *
 * The hash lives in RAM next to the masked result and is never persisted or logged. The provider id
 * is part of the input because two providers may issue overlapping number ranges.
 */
object CardFingerprint {
    /**
     * Returns null when [number] has no digit, so a check without an identified card never matches
     * another one. Letters are kept because free-text providers issue alphanumeric numbers.
     */
    fun of(providerId: ProviderId, number: String): String? {
        val normalized = number.filter { it.isLetterOrDigit() }.uppercase()
        if (normalized.none { it in '0'..'9' }) return null
        val digest = MessageDigest.getInstance("SHA-256").digest("$providerId|$normalized".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun of(card: CardData): String? = of(card.providerId, card.number)
}
