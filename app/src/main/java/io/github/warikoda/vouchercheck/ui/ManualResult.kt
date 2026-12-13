// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui

import androidx.annotation.StringRes
import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.result.BalanceParser

enum class ManualStatus(val raw: String, @StringRes val labelRes: Int) {
    ACTIVE("active", R.string.status_active),
    EMPTY("empty", R.string.status_empty),
    EXPIRED("expired", R.string.status_expired),
    BLOCKED("blocked", R.string.status_blocked),
}

data class ManualResult(val balance: String, val status: String?, val expiry: String?)

data class ManualResultInput(
    val balance: String = "",
    val status: ManualStatus? = null,
    val expiry: String = "",
) {
    val balanceValid: Boolean get() = normalizedBalance() != null
    val expiryValid: Boolean get() = expiry.isBlank() || BalanceParser.parseExpiry(expiry.trim()) != null

    fun toResult(): ManualResult? {
        val normalized = normalizedBalance() ?: return null
        if (!expiryValid) return null
        return ManualResult(normalized, status?.raw, expiry.trim().takeIf(String::isNotEmpty))
    }

    private fun normalizedBalance(): String? {
        val match = AMOUNT.matchEntire(balance.trim()) ?: return null
        val (whole, fraction) = match.destructured
        val raw = "$whole,${fraction.padEnd(2, '0')} €"
        return raw.takeIf { BalanceParser.parseAmount(it) != null }
    }

    private companion object {
        val AMOUNT = Regex("([0-9]{1,9})(?:[.,]([0-9]{1,2}))?")
    }
}
