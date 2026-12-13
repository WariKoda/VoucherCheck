// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.scan

/**
 * PIN digit boxes. Typing fills the first empty box. Selecting a box puts it into replace mode: the
 * next digit overwrites it, so one OCR misread is fixed with two taps (box, digit) without retyping
 * the other digits.
 *
 * [edited] is set by any user action and stops OCR suggestions from overwriting the user's input.
 * [suggested] is true while the content is an untouched OCR suggestion.
 */
class PinEntryState private constructor(
    val length: Int,
    private val digits: List<Char?>,
    val selectedIndex: Int?,
    val edited: Boolean,
    val suggested: Boolean,
) {
    init {
        require(length > 0) { "PIN length must be positive: $length" }
        require(digits.size == length) { "Expected $length boxes, got ${digits.size}" }
        require(selectedIndex == null || selectedIndex in 0 until length) { "Selected box out of range: $selectedIndex" }
    }

    val filledCount: Int get() = digits.count { it != null }

    /** The PIN when every box is filled, otherwise null. */
    val pin: String? get() = if (filledCount == length) digits.joinToString("") else null

    fun digitAt(index: Int): Char? = digits[index]

    fun select(index: Int): PinEntryState {
        require(index in 0 until length) { "Box out of range: $index" }
        return copy(selectedIndex = if (selectedIndex == index) null else index)
    }

    fun inputDigit(digit: Char): PinEntryState {
        require(digit in '0'..'9') { "Not a digit" }
        val target = selectedIndex ?: digits.indexOfFirst { it == null }.takeIf { it >= 0 } ?: return this
        return copy(digits = digits.toMutableList().also { it[target] = digit }, selectedIndex = null, edited = true, suggested = false)
    }

    fun backspace(): PinEntryState {
        val target = selectedIndex ?: digits.indexOfLast { it != null }.takeIf { it >= 0 } ?: return this
        if (digits[target] == null) return this
        return copy(digits = digits.toMutableList().also { it[target] = null }, edited = true, suggested = false)
    }

    fun clear(): PinEntryState = PinEntryState(length, List(length) { null }, null, edited = true, suggested = false)

    /** Applies an OCR reading unless the user already touched the PIN. */
    fun applySuggestion(suggestion: String): PinEntryState {
        require(suggestion.length == length && suggestion.all { it in '0'..'9' }) { "Suggestion does not fit $length boxes" }
        if (edited) return this
        return PinEntryState(length, suggestion.toList(), null, edited = false, suggested = true)
    }

    override fun toString(): String = "PinEntryState(${"•".repeat(filledCount)}/$length)"

    private fun copy(
        digits: List<Char?> = this.digits,
        selectedIndex: Int? = this.selectedIndex,
        edited: Boolean = this.edited,
        suggested: Boolean = this.suggested,
    ) = PinEntryState(length, digits, selectedIndex, edited, suggested)

    companion object {
        fun empty(length: Int) = PinEntryState(length, List(length) { null }, null, edited = false, suggested = false)
    }
}
