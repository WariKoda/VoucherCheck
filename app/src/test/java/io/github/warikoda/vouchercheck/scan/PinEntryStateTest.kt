// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PinEntryStateTest {
    private fun typed(vararg digits: Char): PinEntryState =
        digits.fold(PinEntryState.empty(4)) { state, digit -> state.inputDigit(digit) }

    @Test fun typingFillsBoxesLeftToRightAndCompletesThePin() {
        val state = typed('4', '2', '4')
        assertNull(state.pin)
        assertEquals(3, state.filledCount)
        assertEquals("4242", state.inputDigit('2').pin)
    }

    @Test fun extraDigitsOnAFullPinAreIgnored() {
        val full = typed('1', '2', '3', '4')
        assertSame(full, full.inputDigit('9'))
    }

    @Test fun selectingABoxReplacesOnlyThatDigit() {
        val fixed = typed('4', '2', '4', '8').select(3).inputDigit('2')
        assertEquals("4242", fixed.pin)
        assertNull(fixed.selectedIndex)
    }

    @Test fun selectionPointsTheNextDigitAtTheChosenBoxEvenWhenOthersAreEmpty() {
        val state = typed('1').select(2).inputDigit('7')
        assertEquals('1', state.digitAt(0))
        assertNull(state.digitAt(1))
        assertEquals('7', state.digitAt(2))
    }

    @Test fun tappingTheSelectedBoxAgainDeselectsIt() {
        val state = typed('1', '2').select(1)
        assertEquals(1, state.selectedIndex)
        assertNull(state.select(1).selectedIndex)
    }

    @Test fun backspaceRemovesTheLastDigit() {
        assertEquals(listOf('1', '2', null, null), (0 until 4).map { typed('1', '2', '3').backspace().digitAt(it) })
    }

    @Test fun backspaceOnASelectedBoxClearsThatBoxAndKeepsTheSelection() {
        val state = typed('1', '2', '3', '4').select(1).backspace()
        assertNull(state.digitAt(1))
        assertEquals('4', state.digitAt(3))
        assertEquals(1, state.selectedIndex)
        assertNull(state.pin)
    }

    @Test fun backspaceOnAnEmptyPinChangesNothing() {
        val empty = PinEntryState.empty(4)
        assertSame(empty, empty.backspace())
    }

    @Test fun clearEmptiesEverythingAndCountsAsAnEdit() {
        val cleared = typed('1', '2').select(0).clear()
        assertEquals(0, cleared.filledCount)
        assertNull(cleared.selectedIndex)
        assertTrue(cleared.edited)
    }

    @Test fun suggestionFillsAnUntouchedPin() {
        val state = PinEntryState.empty(4).applySuggestion("4242")
        assertEquals("4242", state.pin)
        assertTrue(state.suggested)
        assertFalse(state.edited)
    }

    @Test fun suggestionNeverOverwritesUserInput() {
        val state = typed('9').applySuggestion("4242")
        assertEquals('9', state.digitAt(0))
        assertNull(state.pin)
    }

    @Test fun suggestionNeverOverwritesAClearedPin() {
        assertEquals(0, PinEntryState.empty(4).clear().applySuggestion("4242").filledCount)
    }

    @Test fun correctingASuggestedDigitMarksItAsEditedAndKeepsTheRest() {
        val corrected = PinEntryState.empty(4).applySuggestion("4248").select(3).inputDigit('2')
        assertEquals("4242", corrected.pin)
        assertTrue(corrected.edited)
        assertFalse(corrected.suggested)
        assertEquals("4242", corrected.applySuggestion("1111").pin)
    }

    @Test fun suggestionOfTheWrongLengthFailsHard() {
        assertThrows(IllegalArgumentException::class.java) { PinEntryState.empty(4).applySuggestion("424") }
        assertThrows(IllegalArgumentException::class.java) { PinEntryState.empty(4).applySuggestion("42a2") }
    }

    @Test fun invalidInputFailsHard() {
        assertThrows(IllegalArgumentException::class.java) { PinEntryState.empty(4).inputDigit('x') }
        assertThrows(IllegalArgumentException::class.java) { PinEntryState.empty(4).select(4) }
        assertThrows(IllegalArgumentException::class.java) { PinEntryState.empty(0) }
    }

    @Test fun otherLengthsWork() {
        assertEquals("123456", "123456".fold(PinEntryState.empty(6)) { s, c -> s.inputDigit(c) }.pin)
    }

    @Test fun toStringHidesTheDigits() {
        assertEquals("PinEntryState(••/4)", typed('1', '2').toString())
    }
}
