// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.flow.CheckStepState
import io.github.warikoda.vouchercheck.provider.ProviderConfig
import io.github.warikoda.vouchercheck.result.BalanceParser
import io.github.warikoda.vouchercheck.result.BalanceResult

enum class AutofillState { PENDING, FILLED, MISSING_FIELDS, COPY_BAR_ONLY }

data class CheckPageState(
    val progress: Int,
    val pageReady: Boolean,
    val autofill: AutofillState,
    val errorText: String?,
    val result: BalanceResult?,
    val grabFoundNothing: Boolean,
    val loadError: String?,
) {
    init {
        require(progress in 0..100)
    }

    val step: CheckStepState
        get() = when {
            autofill == AutofillState.COPY_BAR_ONLY || autofill == AutofillState.MISSING_FIELDS -> CheckStepState.COPY_BAR_FALLBACK
            autofill == AutofillState.FILLED -> CheckStepState.FILLED
            pageReady -> CheckStepState.READY
            else -> CheckStepState.LOADING
        }

    fun withProgress(percent: Int): CheckPageState = copy(progress = percent)

    fun withLoadError(description: String): CheckPageState = copy(loadError = description)

    fun bridgeUnavailable(): CheckPageState = copy(autofill = AutofillState.COPY_BAR_ONLY)

    fun forReload(): CheckPageState = copy(
        progress = 0,
        pageReady = false,
        autofill = if (autofill == AutofillState.COPY_BAR_ONLY) AutofillState.COPY_BAR_ONLY else AutofillState.PENDING,
        errorText = null,
        grabFoundNothing = false,
        loadError = null,
    )

    fun withMessage(message: PageMessage, card: CardData): CheckPageState {
        if (autofill == AutofillState.COPY_BAR_ONLY) return this
        val base = copy(grabFoundNothing = false)
        return when (message) {
            PageMessage.Ready -> base.copy(
                pageReady = true,
                autofill = if (autofill == AutofillState.MISSING_FIELDS) AutofillState.PENDING else autofill,
            )
            is PageMessage.Filled -> base.copy(pageReady = true, autofill = AutofillState.FILLED)
            // Another frame (e.g. the host page around an iframe form) may time out after the form frame filled.
            is PageMessage.MissingFields ->
                if (autofill == AutofillState.FILLED) this else base.copy(autofill = AutofillState.MISSING_FIELDS)
            is PageMessage.ResultDetected -> base.copy(
                result = BalanceParser.parse(card, message.balance, message.status, message.expiry),
                errorText = null,
            )
            PageMessage.NoResult -> copy(grabFoundNothing = true)
            is PageMessage.ErrorDetected -> base.copy(errorText = message.text)
        }
    }

    companion object {
        fun initial(provider: ProviderConfig): CheckPageState = CheckPageState(
            progress = 0,
            pageReady = false,
            autofill = if (provider.selectors == null) AutofillState.COPY_BAR_ONLY else AutofillState.PENDING,
            errorText = null,
            result = null,
            grabFoundNothing = false,
            loadError = null,
        )
    }
}
