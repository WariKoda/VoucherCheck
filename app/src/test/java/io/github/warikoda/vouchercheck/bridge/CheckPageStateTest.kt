// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.flow.CheckStepState
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import io.github.warikoda.vouchercheck.provider.SelectorVerificationState
import io.github.warikoda.vouchercheck.result.CardStatus
import io.github.warikoda.vouchercheck.result.MoneyAmount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckPageStateTest {
    private val card = CardData(ProviderId.LIDL, "013900000000000043", null, "4242")
    private val initial = CheckPageState.initial(ProviderRegistry[ProviderId.LIDL])

    @Test fun providerWithSelectorsStartsPending() {
        assertEquals(AutofillState.PENDING, initial.autofill)
        assertEquals(CheckStepState.LOADING, initial.step)
        assertEquals(0, initial.progress)
        assertFalse(initial.pageReady)
    }

    @Test fun providerWithoutSelectorsStartsCopyBarOnly() {
        val state = CheckPageState.initial(ProviderRegistry[ProviderId.ACTION])
        assertEquals(AutofillState.COPY_BAR_ONLY, state.autofill)
        assertEquals(CheckStepState.COPY_BAR_FALLBACK, state.step)
    }

    @Test fun readyThenFilledAdvancesTheStep() {
        val ready = initial.withMessage(PageMessage.Ready, card)
        assertTrue(ready.pageReady)
        assertEquals(CheckStepState.READY, ready.step)
        val filled = ready.withMessage(PageMessage.Filled(2), card)
        assertEquals(AutofillState.FILLED, filled.autofill)
        assertEquals(CheckStepState.FILLED, filled.step)
    }

    @Test fun missingFieldsShowsTheCopyBarAndLaterReadyRecovers() {
        val missing = initial.withMessage(PageMessage.MissingFields(listOf("#pin")), card)
        assertEquals(AutofillState.MISSING_FIELDS, missing.autofill)
        assertEquals(CheckStepState.COPY_BAR_FALLBACK, missing.step)
        val recovered = missing.withMessage(PageMessage.Ready, card)
        assertEquals(AutofillState.PENDING, recovered.autofill)
        assertEquals(CheckStepState.READY, recovered.step)
    }

    @Test fun missingFieldsFromAnotherFrameDoesNotUndoFilled() {
        val filled = initial.withMessage(PageMessage.Filled(2), card)
        assertEquals(filled, filled.withMessage(PageMessage.MissingFields(listOf("#pin")), card))
    }

    @Test fun selectorMissingOnVerifiedProviderStillShowsCopyBar() {
        val missing = initial.withMessage(PageMessage.MissingFields(listOf("#pin")), card)
        assertTrue(missing.step.showCopyBar(SelectorVerificationState.VERIFIED_LIVE))
        assertFalse(initial.step.showCopyBar(SelectorVerificationState.VERIFIED_LIVE))
        assertTrue(initial.step.showCopyBar(SelectorVerificationState.SELECTORS_UNVERIFIED))
    }

    @Test fun resultIsParsedAgainstTheCard() {
        val state = initial.withMessage(
            PageMessage.ResultDetected("25,00 €", "Aktiv", "31.12.2027", ResultTrigger.MUTATION),
            card,
        )
        val result = checkNotNull(state.result)
        assertEquals(MoneyAmount(2500), result.amount)
        assertEquals(CardStatus.ACTIVE, result.status)
        assertEquals("•••• 0043", result.maskedNumber)
        assertNull(result.unreadableAmount)
    }

    @Test fun unreadableAmountStaysVerbatim() {
        val state = initial.withMessage(PageMessage.ResultDetected("viel Geld", null, null, ResultTrigger.MANUAL), card)
        val result = checkNotNull(state.result)
        assertEquals("viel Geld", result.unreadableAmount)
        assertNull(result.amount)
    }

    @Test fun errorIsRecordedAndClearedByLaterResult() {
        val failed = initial.withMessage(PageMessage.ErrorDetected("Ungültige Kartennummer oder PIN"), card)
        assertEquals("Ungültige Kartennummer oder PIN", failed.errorText)
        val solved = failed.withMessage(PageMessage.ResultDetected("1,00 €", null, null, ResultTrigger.MUTATION), card)
        assertNull(solved.errorText)
        assertNotNull(solved.result)
    }

    @Test fun noResultIsFlaggedUntilTheNextMessage() {
        val none = initial.withMessage(PageMessage.NoResult, card)
        assertTrue(none.grabFoundNothing)
        assertFalse(none.withMessage(PageMessage.Ready, card).grabFoundNothing)
    }

    @Test fun copyBarOnlyAbsorbsEveryPageMessage() {
        val bridgeless = CheckPageState.initial(ProviderRegistry[ProviderId.MUELLER])
        val muellerCard = CardData(ProviderId.MUELLER, "1234567890123456", null, "4242")
        assertEquals(bridgeless, bridgeless.withMessage(PageMessage.Filled(1), muellerCard))
        assertEquals(bridgeless, bridgeless.withMessage(PageMessage.ResultDetected("1,00 €", null, null, ResultTrigger.MANUAL), muellerCard))
    }

    @Test fun unsupportedBridgeFallsBackToCopyBar() {
        assertEquals(AutofillState.COPY_BAR_ONLY, initial.bridgeUnavailable().autofill)
    }

    @Test fun progressAndLoadErrorAreTracked() {
        assertEquals(60, initial.withProgress(60).progress)
        assertEquals("HTTP 403", initial.withLoadError("HTTP 403").loadError)
        assertThrows(IllegalArgumentException::class.java) { initial.withProgress(101) }
        assertThrows(IllegalArgumentException::class.java) { initial.withProgress(-1) }
    }

    @Test fun reloadResetsFilledAndErrorStateWhilePreservingCopyBarOnly() {
        val loaded = initial
            .withProgress(100)
            .withMessage(PageMessage.Filled(2), card)
            .withMessage(PageMessage.ErrorDetected("Portal error"), card)
            .withMessage(PageMessage.NoResult, card)
            .withLoadError("Transient error")
            .forReload()
        assertEquals(0, loaded.progress)
        assertFalse(loaded.pageReady)
        assertEquals(AutofillState.PENDING, loaded.autofill)
        assertNull(loaded.errorText)
        assertFalse(loaded.grabFoundNothing)
        assertNull(loaded.loadError)

        val copyOnly = CheckPageState.initial(ProviderRegistry[ProviderId.ACTION]).forReload()
        assertEquals(AutofillState.COPY_BAR_ONLY, copyOnly.autofill)
    }
}
