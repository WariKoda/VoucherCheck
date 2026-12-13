// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui

import io.github.warikoda.vouchercheck.bridge.AutofillState
import io.github.warikoda.vouchercheck.bridge.CheckPageState
import io.github.warikoda.vouchercheck.provider.ProviderConfig
import io.github.warikoda.vouchercheck.ui.theme.StatusTone

sealed interface CheckStatus {
    val tone: StatusTone

    data class LoadError(val description: String) : CheckStatus {
        override val tone get() = StatusTone.ERROR
    }

    data class PortalError(val text: String) : CheckStatus {
        override val tone get() = StatusTone.ERROR
    }

    data object GrabEmpty : CheckStatus {
        override val tone get() = StatusTone.WARNING
    }

    data object Filled : CheckStatus {
        override val tone get() = StatusTone.SUCCESS
    }

    data object MissingFields : CheckStatus {
        override val tone get() = StatusTone.WARNING
    }

    data object NoSelectors : CheckStatus {
        override val tone get() = StatusTone.NEUTRAL
    }

    data object BridgeUnavailable : CheckStatus {
        override val tone get() = StatusTone.WARNING
    }

    data object PageReady : CheckStatus {
        override val tone get() = StatusTone.NEUTRAL
    }

    data class Loading(val percent: Int) : CheckStatus {
        override val tone get() = StatusTone.NEUTRAL
    }

    companion object {
        fun of(page: CheckPageState, provider: ProviderConfig): CheckStatus = when {
            page.loadError != null -> LoadError(page.loadError)
            page.errorText != null -> PortalError(page.errorText)
            page.grabFoundNothing -> GrabEmpty
            page.autofill == AutofillState.FILLED -> Filled
            page.autofill == AutofillState.MISSING_FIELDS -> MissingFields
            page.autofill == AutofillState.COPY_BAR_ONLY ->
                if (provider.selectors == null) NoSelectors else BridgeUnavailable
            page.pageReady -> PageReady
            else -> Loading(page.progress)
        }
    }
}
