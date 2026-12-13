package io.github.warikoda.vouchercheck.provider

import io.github.warikoda.vouchercheck.card.NumberFormat
import java.net.URI

@ConsistentCopyVisibility
data class ProviderConfig internal constructor(
    val id: ProviderId,
    val displayName: String,
    val checkUrl: String,
    val numberFormat: NumberFormat,
    val pinLength: Int? = null,
    val scanLayout: ScanLayoutSpec = ScanLayoutSpec.NONE,
    val confirmScannedNumber: Boolean = false,
    val selectors: AutofillSelectors? = null,
    val verification: SelectorVerificationState = if (selectors == null)
        SelectorVerificationState.COPY_BAR_ONLY else SelectorVerificationState.SELECTORS_UNVERIFIED,
    val thirdPartyCookies: Boolean = false,
    val reloadOnNextCard: Boolean = false,
    val allowedOrigins: Set<String> = setOf("https://${URI(checkUrl).host}"),
    val numberTextRegion: RelativeRect? = null,
) {
    val requiresPin: Boolean get() = pinLength != null
    val allowedHosts: Set<String> = allowedOrigins.map { URI(it).host }.toSet()

    init {
        require(allowedOrigins.all {
            val origin = URI(it)
            origin.scheme == "https" && origin.host != null && origin.userInfo == null &&
                origin.rawPath.isEmpty() && origin.rawQuery == null && origin.rawFragment == null
        })
        val page = URI(checkUrl)
        require(page.scheme == "https" && page.userInfo == null && "https://${page.rawAuthority}" in allowedOrigins)
        require(pinLength == null || pinLength in 3..8)
        require((scanLayout.pinRegion != null) == requiresPin)
        require((selectors == null) == (verification == SelectorVerificationState.COPY_BAR_ONLY))
        if (selectors != null) {
            require(selectors.numberFields.size == numberFormat.partCount)
            require((selectors.pinField != null) == requiresPin)
        }
    }
}
