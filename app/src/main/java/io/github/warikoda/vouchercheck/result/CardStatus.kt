package io.github.warikoda.vouchercheck.result

sealed interface CardStatus {
    data object ACTIVE : CardStatus
    data object INACTIVE : CardStatus
    data object EMPTY : CardStatus
    data object EXPIRED : CardStatus
    data object BLOCKED : CardStatus
    data class UNKNOWN(val rawLabel: String) : CardStatus
}
