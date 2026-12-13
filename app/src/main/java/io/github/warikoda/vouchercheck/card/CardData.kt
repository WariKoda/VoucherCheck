package io.github.warikoda.vouchercheck.card

import io.github.warikoda.vouchercheck.provider.ProviderId

class CardData internal constructor(
    val providerId: ProviderId,
    val part1: String,
    val part2: String?,
    val pin: String?,
) {
    val number: String get() = part1 + part2.orEmpty()
    val maskedNumber: String get() = CardMasker.mask(number)

    override fun toString(): String = "CardData($providerId, $maskedNumber)"
}
