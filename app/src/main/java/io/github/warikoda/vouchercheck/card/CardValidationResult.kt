package io.github.warikoda.vouchercheck.card

sealed interface CardValidationResult {
    data class Valid(val card: CardData) : CardValidationResult
    data class Invalid(val reason: CardValidationReason) : CardValidationResult
}

enum class CardValidationReason {
    EMPTY_NUMBER, INVALID_CHARACTERS, WRONG_LENGTH, WRONG_PREFIX, MISSING_PIN, INVALID_PIN, UNEXPECTED_PIN,
}
