package io.github.warikoda.vouchercheck.result

import io.github.warikoda.vouchercheck.provider.ProviderId
import java.time.LocalDate

@ConsistentCopyVisibility
data class BalanceResult internal constructor(
    val providerId: ProviderId,
    val maskedNumber: String,
    val amount: MoneyAmount?,
    val status: CardStatus?,
    val expiry: LocalDate?,
    val unreadableAmount: String?,
    val fingerprint: String? = null,
)
