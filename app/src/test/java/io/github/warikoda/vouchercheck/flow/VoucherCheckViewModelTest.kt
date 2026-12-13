package io.github.warikoda.vouchercheck.flow

import io.github.warikoda.vouchercheck.card.BarcodeParser
import io.github.warikoda.vouchercheck.card.CardValidationResult
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.result.MoneyAmount
import org.junit.Assert.*
import org.junit.Test

class VoucherCheckViewModelTest {
    private val id = ProviderId.LIDL
    private val capture = (BarcodeParser.parse(id, "013900000000000043", "4242") as CardValidationResult.Valid).card
    private val otherCapture = (BarcodeParser.parse(id, "999999999999999999", "0000") as CardValidationResult.Valid).card

    @Test fun nextCardKeepsSessionAndResultsOnlyRetainMask() {
        var wipes = 0
        val model = VoucherCheckViewModel { wipes++ }
        assertEquals(AppRoute.ProviderList, model.state.value.route)
        model.chooseProvider(id)
        model.captured(capture)
        val checkId = (model.state.value.route as AppRoute.Check).checkId
        assertFalse(model.resultReceived(CheckId(), "12,34 €"))
        assertTrue(model.resultReceived(checkId, "12,34 €"))
        assertFalse(model.resultReceived(checkId, "12,34 €"))
        val result = model.state.value.route as AppRoute.Result
        assertEquals("•••• 0043", result.balance.maskedNumber)
        assertFalse(result.toString().contains("4242"))
        model.scanNext()
        assertEquals(AppRoute.Scanner(id), model.state.value.route)
        model.captured(otherCapture)
        model.resultReceived((model.state.value.route as AppRoute.Check).checkId, "unknown amount")
        assertEquals(2, model.state.value.tally.cardCount)
        assertEquals(1234L, model.state.value.tally.totalCents)
        assertEquals(1, model.state.value.tally.unreadableCount)
        assertEquals(0, wipes)
        model.switchProvider()
        model.endSession()
        assertEquals(0, model.state.value.tally.cardCount)
        assertEquals(1, wipes)
    }

    @Test fun staleResultForPreviousCardOfSameProviderIsIgnored() {
        val model = VoucherCheckViewModel {}
        model.chooseProvider(id)
        model.captured(capture)
        val firstCheckId = (model.state.value.route as AppRoute.Check).checkId
        assertTrue(model.resultReceived(firstCheckId, "12,34 €"))
        model.scanNext()
        model.captured(otherCapture)
        val secondCheckId = (model.state.value.route as AppRoute.Check).checkId
        assertFalse(model.resultReceived(firstCheckId, "12,34 €"))
        assertTrue(model.resultReceived(secondCheckId, "1,23 €"))
        assertEquals(1357L, model.state.value.tally.totalCents)
    }

    @Test fun backDropsCaptureAndSettingsCanClearWebView() {
        var wipes = 0
        val model = VoucherCheckViewModel { wipes++ }
        model.chooseProvider(id)
        model.captured(capture)
        assertThrows(IllegalStateException::class.java) { model.openSettings() }
        assertTrue(model.back())
        assertEquals(AppRoute.Scanner(id), model.state.value.route)
        assertTrue(model.back())
        model.openSettings()
        model.clearWebViewData()
        assertEquals(AppRoute.Settings, model.state.value.route)
        assertEquals(1, wipes)
        assertTrue(model.back())
        assertFalse(model.back())
    }

    @Test fun firstResultIsNotFlaggedAsDuplicate() {
        val model = VoucherCheckViewModel {}
        model.chooseProvider(id)
        model.captured(capture)
        assertTrue(model.resultReceived((model.state.value.route as AppRoute.Check).checkId, "12,34 €"))
        val result = model.state.value.route as AppRoute.Result
        assertFalse(result.wasDuplicate)
        assertNull(result.previousResult)
    }

    @Test fun rescanningTheSameCardUpdatesTheEntryAndFlagsTheDuplicate() {
        val model = VoucherCheckViewModel {}
        model.chooseProvider(id)
        model.captured(capture)
        model.resultReceived((model.state.value.route as AppRoute.Check).checkId, "12,34 €")
        model.scanNext()
        model.captured(capture)
        assertTrue(model.resultReceived((model.state.value.route as AppRoute.Check).checkId, "5,00 €"))

        val result = model.state.value.route as AppRoute.Result
        assertTrue(result.wasDuplicate)
        assertEquals(MoneyAmount(1234), result.previousResult?.amount)
        assertEquals(MoneyAmount(500), result.balance.amount)
        assertEquals(1, model.state.value.tally.cardCount)
        assertEquals(500L, model.state.value.tally.totalCents)
    }
}
