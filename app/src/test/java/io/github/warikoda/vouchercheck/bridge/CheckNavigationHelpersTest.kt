// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckNavigationHelpersTest {
    private val edekaCheckUrl = "https://evci.pin-host.com/evci/#/guthabenabfrage"
    private val edekaSaldoUrl = "https://evci.pin-host.com/evci/#/saldo"
    private val lidlCheckUrl = "https://www.lidl.de/c/lidl-geschenkkarten/s10007775"

    @Test fun spaResultRouteTriggersReturnToCheckUrl() {
        assertTrue(needsReturnToCheckUrl(edekaSaldoUrl, edekaCheckUrl))
        assertTrue(isSameDocumentHashChange(edekaSaldoUrl, edekaCheckUrl))
    }

    @Test fun matchingCheckUrlOrQueryVariationDoesNotForceReturn() {
        assertFalse(needsReturnToCheckUrl(edekaCheckUrl, edekaCheckUrl))
        assertFalse(needsReturnToCheckUrl(lidlCheckUrl, lidlCheckUrl))
        assertFalse(needsReturnToCheckUrl("$lidlCheckUrl?consent=1", lidlCheckUrl))
        assertFalse(isSameDocumentHashChange(edekaCheckUrl, edekaCheckUrl))
    }

    @Test fun blankAboutBlankOrDifferentPathOrOriginAreHandled() {
        assertFalse(needsReturnToCheckUrl(null, lidlCheckUrl))
        assertFalse(needsReturnToCheckUrl("", lidlCheckUrl))
        assertFalse(needsReturnToCheckUrl("about:blank", lidlCheckUrl))
        assertTrue(needsReturnToCheckUrl("https://www.lidl.de/other", lidlCheckUrl))
        assertTrue(needsReturnToCheckUrl("https://example.org/c/lidl-geschenkkarten/s10007775", lidlCheckUrl))
        assertFalse(isSameDocumentHashChange("https://www.lidl.de/other", lidlCheckUrl))
    }

    @Test fun shouldReloadForNextCardReloadsWhenConfiguredOrOutsideCheckUrl() {
        val lidl = ProviderRegistry[ProviderId.LIDL]
        val edeka = ProviderRegistry[ProviderId.EDEKA]
        assertTrue(shouldReloadForNextCard(lidlCheckUrl, lidl))
        assertFalse(shouldReloadForNextCard(edekaCheckUrl, edeka))
        assertTrue(shouldReloadForNextCard(edekaSaldoUrl, edeka))
    }
}
