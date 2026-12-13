// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.security

import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.flow.AppRoute
import io.github.warikoda.vouchercheck.flow.CheckId
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.result.BalanceParser
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureWindowTest {
    private val card = CardData(ProviderId.LIDL, "013900000000000043", null, "4242")
    private val scanner = AppRoute.Scanner(ProviderId.LIDL)
    private val check = AppRoute.Check(CheckId(), card)
    private val result = AppRoute.Result(BalanceParser.parse(card, "12,34 €"))

    @Test fun flagSecureIsOnForScannerAndCheckWhenEnabled() {
        assertTrue(shouldEnableFlagSecure(scanner, true))
        assertTrue(shouldEnableFlagSecure(check, true))
    }

    @Test fun flagSecureIsOffForProviderListResultAndSettingsEvenWhenEnabled() {
        assertFalse(shouldEnableFlagSecure(AppRoute.ProviderList, true))
        assertFalse(shouldEnableFlagSecure(result, true))
        assertFalse(shouldEnableFlagSecure(AppRoute.Settings, true))
    }

    @Test fun flagSecureIsOffEverywhereWhenDisabled() {
        listOf(AppRoute.ProviderList, scanner, check, result, AppRoute.Settings).forEach {
            assertFalse(it.toString(), shouldEnableFlagSecure(it, false))
        }
    }
}
