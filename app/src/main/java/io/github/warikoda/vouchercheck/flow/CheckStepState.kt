package io.github.warikoda.vouchercheck.flow

import io.github.warikoda.vouchercheck.provider.SelectorVerificationState

class CheckId internal constructor()

enum class CheckStepState {
    LOADING, READY, FILLED, COPY_BAR_FALLBACK;

    fun showCopyBar(verification: SelectorVerificationState): Boolean =
        verification != SelectorVerificationState.VERIFIED_LIVE || this == COPY_BAR_FALLBACK
}
