package io.github.warikoda.vouchercheck.provider

import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class ProviderRegistryTest {
    @Test fun catalogUsesDocumentedOrderAndHttpsOrigins() {
        assertEquals(listOf("LIDL", "ALDI", "ALDI_NORD_EINKAUF", "ACTION", "WOOLWORTH", "EDEKA",
            "BUDNI", "DM", "MUELLER"), ProviderRegistry.all.map { it.id.name })
        for (profile in ProviderRegistry.all) {
            val uri = URI(profile.checkUrl)
            assertEquals("https", uri.scheme)
            assertTrue("https://${uri.authority}" in profile.allowedOrigins)
            assertTrue(uri.host in profile.allowedHosts)
            assertEquals(profile.selectors == null, profile.verification == SelectorVerificationState.COPY_BAR_ONLY)
            assertEquals(profile.requiresPin, profile.scanLayout != ScanLayoutSpec.NONE)
            profile.selectors?.let { assertEquals(profile.requiresPin, it.pinField != null) }
        }
    }

    @Test fun sharedRetailerSelectorsRespectTenantAndVerification() {
        val edeka = ProviderRegistry[ProviderId.EDEKA]
        val budni = ProviderRegistry[ProviderId.BUDNI]
        assertEquals(SelectorVerificationState.SELECTORS_UNVERIFIED, edeka.verification)
        assertEquals(listOf("#cardNumber1", "#cardNumber2"), edeka.selectors!!.numberFields)
        assertEquals("#pin", edeka.selectors.pinField)
        assertEquals(".remaining-balance .amount", edeka.selectors.balance)
        assertEquals(".expiry-date", edeka.selectors.expiry)
        assertEquals(".status", edeka.selectors.status)
        assertEquals(listOf(".error-message"), edeka.selectors.errors)
        assertNull(budni.selectors!!.pinField)
        assertEquals("https://evci.pin-host.com/bvci/#/guthabenabfrage", budni.checkUrl)
    }

    @Test fun aldiGiftCardIncludesIframeOriginAndTableSelectors() {
        val aldi = ProviderRegistry[ProviderId.ALDI]
        assertTrue(aldi.thirdPartyCookies)
        assertTrue("https://aldi-balance.epayworldwide.com" in aldi.allowedOrigins)
        assertEquals("Guthaben", aldi.selectors!!.balanceTable!!.labelText)
    }

    @Test fun lidlVerifiesSelectorsAndReloadsBetweenCards() {
        val lidl = ProviderRegistry[ProviderId.LIDL]
        assertEquals(SelectorVerificationState.VERIFIED_LIVE, lidl.verification)
        assertTrue(lidl.reloadOnNextCard)
    }
}
