// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import android.content.Context
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import io.github.warikoda.vouchercheck.provider.ProviderConfig

class WebViewHolder(private val context: Context) {
    val webView: WebView by lazy { WebView(context).also(CheckWebViewController::harden) }

    private var controller: CheckWebViewController? = null

    fun controllerFor(provider: ProviderConfig, listener: CheckWebViewController.Listener): CheckWebViewController {
        controller?.takeIf { it.provider.id == provider.id }?.let {
            it.rebind(listener)
            return it
        }
        releaseController()
        return CheckWebViewController(webView, provider, listener).also {
            it.attach(readBridgeTemplate())
            controller = it
        }
    }

    fun releaseController() {
        controller?.detach()
        controller = null
    }

    fun clearAllSessionData() {
        releaseController()
        webView.stopLoading()
        webView.loadUrl(ABOUT_BLANK)
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
        WebStorage.getInstance().deleteAllData()
        webView.clearCache(true)
        webView.clearFormData()
        webView.clearHistory()
    }

    fun destroy() {
        releaseController()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
    }

    private fun readBridgeTemplate(): String =
        context.assets.open(BRIDGE_ASSET).use { it.readBytes().decodeToString() }

    private companion object {
        const val BRIDGE_ASSET = "bridge.js"
        const val ABOUT_BLANK = "about:blank"
    }
}
