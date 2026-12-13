// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui

import io.github.warikoda.vouchercheck.bridge.CheckPageState
import io.github.warikoda.vouchercheck.bridge.PageMessage
import io.github.warikoda.vouchercheck.card.BarcodeParser
import io.github.warikoda.vouchercheck.card.CardValidationResult
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import io.github.warikoda.vouchercheck.ui.theme.StatusTone
import org.junit.Assert.assertEquals
import org.junit.Test

class CheckStatusTest {
    private val lidl = ProviderRegistry[ProviderId.LIDL]
    private val card = (BarcodeParser.parse(ProviderId.LIDL, "013900000000000043", "4242") as CardValidationResult.Valid).card
    private val initial = CheckPageState.initial(lidl)

    @Test fun freshPageIsLoadingAndFollowsProgress() {
        assertEquals(CheckStatus.Loading(0), CheckStatus.of(initial, lidl))
        assertEquals(CheckStatus.Loading(40), CheckStatus.of(initial.withProgress(40), lidl))
    }

    @Test fun readyThenFilledThenMissingFields() {
        val ready = initial.withMessage(PageMessage.Ready, card)
        assertEquals(CheckStatus.PageReady, CheckStatus.of(ready, lidl))
        val filled = ready.withMessage(PageMessage.Filled(2), card)
        assertEquals(CheckStatus.Filled, CheckStatus.of(filled, lidl))
        assertEquals(StatusTone.SUCCESS, CheckStatus.of(filled, lidl).tone)
        val missing = initial.withMessage(PageMessage.MissingFields(listOf("#pin")), card)
        assertEquals(CheckStatus.MissingFields, CheckStatus.of(missing, lidl))
        assertEquals(StatusTone.WARNING, CheckStatus.of(missing, lidl).tone)
    }

    @Test fun providerWithoutSelectorsNeedsManualInput() {
        val action = ProviderRegistry[ProviderId.ACTION]
        assertEquals(CheckStatus.NoSelectors, CheckStatus.of(CheckPageState.initial(action), action))
    }

    @Test fun unavailableBridgeOnAFillableProviderIsReportedAsSuch() {
        assertEquals(CheckStatus.BridgeUnavailable, CheckStatus.of(initial.bridgeUnavailable(), lidl))
    }

    @Test fun portalErrorAndGrabWithoutResultAreSurfaced() {
        val error = initial.withMessage(PageMessage.ErrorDetected("Ungültige Karte"), card)
        assertEquals(CheckStatus.PortalError("Ungültige Karte"), CheckStatus.of(error, lidl))
        assertEquals(StatusTone.ERROR, CheckStatus.of(error, lidl).tone)
        val empty = initial.withMessage(PageMessage.NoResult, card)
        assertEquals(CheckStatus.GrabEmpty, CheckStatus.of(empty, lidl))
    }

    @Test fun loadErrorOutranksEverythingElse() {
        val page = initial.withMessage(PageMessage.ErrorDetected("x"), card).withLoadError("net::ERR_FAILED")
        assertEquals(CheckStatus.LoadError("net::ERR_FAILED"), CheckStatus.of(page, lidl))
    }
}
