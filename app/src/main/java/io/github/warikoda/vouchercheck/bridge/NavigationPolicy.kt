// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import io.github.warikoda.vouchercheck.provider.ProviderConfig
import java.net.URI
import java.net.URISyntaxException

enum class NavigationDecision { ALLOW, ASK_OPEN_EXTERNALLY, BLOCK }

object NavigationPolicy {
    // Subresources and subframes are not host-restricted: CAPTCHA, consent and bot-protection scripts
    // come from hosts that docs/providers-research.md does not fully enumerate, and the bridge itself
    // is already limited to the provider's allowed origins.
    private val inlineSchemes = setOf("data", "blob")
    private const val ABOUT_BLANK = "about:blank"
    private const val HTTPS_PORT = 443

    fun decide(url: String, isMainFrame: Boolean, provider: ProviderConfig): NavigationDecision {
        val uri = try {
            URI(url)
        } catch (_: URISyntaxException) {
            return NavigationDecision.BLOCK
        }
        val scheme = uri.scheme?.lowercase() ?: return NavigationDecision.BLOCK
        if (!isMainFrame && (scheme in inlineSchemes || url == ABOUT_BLANK)) return NavigationDecision.ALLOW
        val authority = uri.rawAuthority
        if (scheme != "https" || authority == null || '@' in authority) return NavigationDecision.BLOCK
        if (uri.port != -1 && uri.port != HTTPS_PORT) return NavigationDecision.BLOCK
        if (!isMainFrame) return NavigationDecision.ALLOW
        val host = uri.host?.lowercase() ?: return NavigationDecision.BLOCK
        return if (host in provider.allowedHosts) NavigationDecision.ALLOW else NavigationDecision.ASK_OPEN_EXTERNALLY
    }
}
