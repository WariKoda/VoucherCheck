// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import io.github.warikoda.vouchercheck.bridge.NavigationDecision.ALLOW
import io.github.warikoda.vouchercheck.bridge.NavigationDecision.ASK_OPEN_EXTERNALLY
import io.github.warikoda.vouchercheck.bridge.NavigationDecision.BLOCK
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationPolicyTest {
    private val lidl = ProviderRegistry[ProviderId.LIDL]
    private val aldi = ProviderRegistry[ProviderId.ALDI]
    private val edeka = ProviderRegistry[ProviderId.EDEKA]

    private fun decide(url: String, main: Boolean, provider: io.github.warikoda.vouchercheck.provider.ProviderConfig = lidl) =
        NavigationPolicy.decide(url, main, provider)

    @Test fun allowedHttpsHostIsAllowedInMainFrame() {
        assertEquals(ALLOW, decide("https://www.lidl.de/c/lidl-geschenkkarten/s10007775", true))
        assertEquals(ALLOW, decide("HTTPS://WWW.LIDL.DE/", true))
    }

    @Test fun everyAllowedOriginOfMultiOriginProviderIsAllowed() {
        assertEquals(ALLOW, decide("https://www.helaba.com/de/aldi", true, aldi))
        assertEquals(ALLOW, decide("https://aldi-balance.epayworldwide.com/balance.php", true, aldi))
    }

    @Test fun hashRoutesDoNotChangeTheDecision() {
        assertEquals(ALLOW, decide("https://evci.pin-host.com/evci/#/saldo", true, edeka))
    }

    @Test fun foreignHttpsHostInMainFrameAsksForExternalOpen() {
        assertEquals(ASK_OPEN_EXTERNALLY, decide("https://example.org/", true))
        assertEquals(ASK_OPEN_EXTERNALLY, decide("https://www.lidl.de.example.org/", true))
        assertEquals(ASK_OPEN_EXTERNALLY, decide("https://www.helaba.com/", true))
    }

    @Test fun httpsSubresourcesAndSubframesOfAnyHostAreAllowed() {
        assertEquals(ALLOW, decide("https://www.google.com/recaptcha/enterprise.js", false))
        assertEquals(ALLOW, decide("https://cdn_host.example.org/consent.js", false))
    }

    @Test fun cleartextHttpIsBlockedEverywhere() {
        assertEquals(BLOCK, decide("http://www.lidl.de/", true))
        assertEquals(BLOCK, decide("http://www.lidl.de/script.js", false))
    }

    @Test fun dangerousSchemesAreBlockedInEveryFrame() {
        listOf(
            "javascript:alert(1)",
            "javascript:void(0)",
            "file:///data/data/io.github.warikoda.vouchercheck/databases/x",
            "content://io.github.warikoda.vouchercheck.provider/x",
            "intent://scan/#Intent;scheme=zxing;end",
            "intent:#Intent;action=android.intent.action.VIEW;end",
            "ftp://www.lidl.de/",
        ).forEach {
            assertEquals(it, BLOCK, decide(it, true))
            assertEquals(it, BLOCK, decide(it, false))
        }
    }

    @Test fun inlineSchemesAreAllowedOnlyBelowTheMainFrame() {
        assertEquals(ALLOW, decide("data:image/svg+xml;base64,AAAA", false))
        assertEquals(ALLOW, decide("blob:https://www.lidl.de/1234", false))
        assertEquals(ALLOW, decide("about:blank", false))
        assertEquals(BLOCK, decide("data:text/html;base64,AAAA", true))
        assertEquals(BLOCK, decide("about:blank", true))
    }

    @Test fun credentialsInUrlAreBlocked() {
        assertEquals(BLOCK, decide("https://www.lidl.de@example.org/", true))
        assertEquals(BLOCK, decide("https://user:secret@www.lidl.de/", false))
    }

    @Test fun nonDefaultPortIsBlocked() {
        assertEquals(BLOCK, decide("https://www.lidl.de:8443/", true))
        assertEquals(ALLOW, decide("https://www.lidl.de:443/", true))
    }

    @Test fun malformedAndEmptyUrlsAreBlocked() {
        assertEquals(BLOCK, decide("", true))
        assertEquals(BLOCK, decide("not a url", true))
        assertEquals(BLOCK, decide("//www.lidl.de/", true))
        assertEquals(BLOCK, decide("https://exa mple.org/", false))
    }
}
