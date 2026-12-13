package io.github.warikoda.vouchercheck.result

import io.github.warikoda.vouchercheck.card.BarcodeParser
import io.github.warikoda.vouchercheck.card.CardValidationResult
import io.github.warikoda.vouchercheck.provider.ProviderId
import org.junit.Assert.*
import org.junit.Test

class SessionTallyTest {
    private fun result(number: String, balance: String, provider: ProviderId = ProviderId.LIDL): BalanceResult {
        val card = (BarcodeParser.parse(provider, number, "0000") as CardValidationResult.Valid).card
        return BalanceParser.parse(card, balance)
    }

    private val first = "999999999999999999"
    private val second = "888888888888888888"

    @Test fun newCardsAreAppendedAndSummed() {
        val a = SessionTally.EMPTY.record(result(first, "10,00 €"))
        assertFalse(a.wasDuplicate)
        assertNull(a.previousResult)
        val b = a.tally.record(result(second, "5,50 €"))
        assertFalse(b.wasDuplicate)
        assertEquals(2, b.tally.cardCount)
        assertEquals(1550L, b.tally.totalCents)
        assertEquals(0, b.tally.unreadableCount)
    }

    @Test fun duplicateWithSameAmountIsNotCountedTwice() {
        val original = result(first, "10,00 €")
        val outcome = SessionTally.EMPTY.add(original).record(result(first, "10,00 €"))
        assertTrue(outcome.wasDuplicate)
        assertEquals(original, outcome.previousResult)
        assertEquals(1, outcome.tally.cardCount)
        assertEquals(1000L, outcome.tally.totalCents)
    }

    @Test fun duplicateWithNewAmountReplacesTheEntryInPlace() {
        val tally = SessionTally.EMPTY
            .add(result(first, "10,00 €"))
            .add(result(second, "5,00 €"))
        val outcome = tally.record(result(first, "2,50 €"))
        assertTrue(outcome.wasDuplicate)
        assertEquals(MoneyAmount(1000), outcome.previousResult?.amount)
        assertEquals(listOf(MoneyAmount(250), MoneyAmount(500)), outcome.tally.results.map { it.amount })
        assertEquals(750L, outcome.tally.totalCents)
    }

    @Test fun duplicateTogglingBetweenReadableAndUnreadableKeepsCountsConsistent() {
        val readable = SessionTally.EMPTY.add(result(first, "10,00 €"))
        val unreadable = readable.record(result(first, "unknown"))
        assertTrue(unreadable.wasDuplicate)
        assertEquals(1, unreadable.tally.cardCount)
        assertEquals(0L, unreadable.tally.totalCents)
        assertEquals(1, unreadable.tally.unreadableCount)

        val readableAgain = unreadable.tally.record(result(first, "7,00 €"))
        assertTrue(readableAgain.wasDuplicate)
        assertEquals(700L, readableAgain.tally.totalCents)
        assertEquals(0, readableAgain.tally.unreadableCount)
    }

    @Test fun sameNumberAtAnotherProviderIsADifferentCard() {
        val outcome = SessionTally.EMPTY.add(result(first, "10,00 €"))
            .record(result("99999999999999999999", "3,00 €", ProviderId.ALDI))
        assertFalse(outcome.wasDuplicate)
        assertEquals(2, outcome.tally.cardCount)
    }

    @Test fun resultsWithoutFingerprintNeverCollide() {
        val unidentified = BalanceResult(ProviderId.LIDL, "••••", MoneyAmount(100), null, null, null)
        assertNull(unidentified.fingerprint)
        val outcome = SessionTally.EMPTY.add(unidentified).record(unidentified)
        assertFalse(outcome.wasDuplicate)
        assertEquals(2, outcome.tally.cardCount)
        assertEquals(200L, outcome.tally.totalCents)
        assertNull(outcome.tally.findByFingerprint(null))
    }

    @Test fun findByFingerprintReturnsTheStoredResult() {
        val stored = result(first, "10,00 €")
        val tally = SessionTally.EMPTY.add(stored)
        assertEquals(stored, tally.findByFingerprint(CardFingerprint.of(ProviderId.LIDL, first)))
        assertNull(tally.findByFingerprint(CardFingerprint.of(ProviderId.LIDL, second)))
    }

    @Test fun overflowStillThrows() {
        val huge = BalanceResult(ProviderId.LIDL, "••••", MoneyAmount(Long.MAX_VALUE), null, null, null, "a")
        val more = BalanceResult(ProviderId.LIDL, "••••", MoneyAmount(1), null, null, null, "b")
        assertThrows(ArithmeticException::class.java) { SessionTally.EMPTY.add(huge).add(more) }
    }
}
