package io.github.warikoda.vouchercheck.flow

import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.result.BalanceResult

sealed interface AppRoute {
    data object ProviderList : AppRoute
    data class Scanner(val providerId: ProviderId) : AppRoute
    data class Check(
        val checkId: CheckId,
        val capture: CardData,
        val step: CheckStepState = CheckStepState.LOADING,
    ) : AppRoute
    data class Result(
        val balance: BalanceResult,
        val wasDuplicate: Boolean = false,
        val previousResult: BalanceResult? = null,
    ) : AppRoute
    data object Settings : AppRoute
}
