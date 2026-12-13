package io.github.warikoda.vouchercheck.flow

import androidx.lifecycle.ViewModel
import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import io.github.warikoda.vouchercheck.result.BalanceParser
import io.github.warikoda.vouchercheck.result.SessionTally
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VoucherCheckState(val route: AppRoute = AppRoute.ProviderList, val tally: SessionTally = SessionTally.EMPTY)

class VoucherCheckViewModel(private val wipeWebViewData: () -> Unit) : ViewModel() {
    private val mutableState = MutableStateFlow(VoucherCheckState())
    val state = mutableState.asStateFlow()

    fun chooseProvider(id: ProviderId) {
        check(state.value.route == AppRoute.ProviderList)
        navigate(AppRoute.Scanner(id))
    }

    fun captured(card: CardData) {
        val scanner = scanRoute()
        require(scanner.providerId == card.providerId)
        require(!ProviderRegistry[card.providerId].requiresPin || card.pin != null)
        navigate(AppRoute.Check(CheckId(), card))
    }

    fun updateCheckStep(checkId: CheckId, step: CheckStepState) {
        val check = state.value.route as? AppRoute.Check ?: return
        if (check.checkId == checkId) navigate(check.copy(step = step))
    }

    fun resultReceived(
        checkId: CheckId,
        amount: String,
        status: String? = null,
        expiry: String? = null,
    ): Boolean {
        val current = state.value
        val check = current.route as? AppRoute.Check ?: return false
        if (check.checkId != checkId) return false
        val balance = BalanceParser.parse(check.capture, amount, status, expiry)
        val outcome = current.tally.record(balance)
        mutableState.value = VoucherCheckState(
            AppRoute.Result(balance, outcome.wasDuplicate, outcome.previousResult),
            outcome.tally,
        )
        return true
    }

    fun scanNext() {
        val result = checkNotNull(state.value.route as? AppRoute.Result)
        navigate(AppRoute.Scanner(result.balance.providerId))
    }

    fun switchProvider() {
        check(state.value.route is AppRoute.Result)
        navigate(AppRoute.ProviderList)
    }

    fun openSettings() {
        check(state.value.route == AppRoute.ProviderList)
        navigate(AppRoute.Settings)
    }

    fun clearWebViewData() {
        check(state.value.route == AppRoute.Settings)
        wipeWebViewData()
    }

    fun back(): Boolean {
        when (val route = state.value.route) {
            AppRoute.ProviderList -> return false
            is AppRoute.Check -> navigate(AppRoute.Scanner(route.capture.providerId))
            is AppRoute.Scanner, is AppRoute.Result, AppRoute.Settings -> navigate(AppRoute.ProviderList)
        }
        return true
    }

    fun endSession() {
        mutableState.value = VoucherCheckState()
        wipeWebViewData()
    }

    private fun scanRoute(): AppRoute.Scanner = checkNotNull(state.value.route as? AppRoute.Scanner)

    private fun navigate(route: AppRoute) {
        mutableState.value = state.value.copy(route = route)
    }
}
