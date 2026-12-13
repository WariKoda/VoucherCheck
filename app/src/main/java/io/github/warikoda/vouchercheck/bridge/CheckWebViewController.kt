// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ScriptHandler
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.warikoda.vouchercheck.BuildConfig
import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.provider.ProviderConfig
import kotlinx.serialization.SerializationException
import java.io.ByteArrayInputStream
import java.net.URI

class CheckWebViewController(
    private val webView: WebView,
    val provider: ProviderConfig,
    listener: Listener,
) {
    interface Listener {
        fun onProgress(percent: Int)
        fun onPageMessage(message: PageMessage)
        fun onProtocolError()
        fun onLoadError(description: String)
        fun onExternalNavigationRequested(url: String)
    }

    private var listener: Listener = listener
    private var scriptHandler: ScriptHandler? = null
    private var replyProxy: JavaScriptReplyProxy? = null
    private var cardAwaitingFill: CardData? = null
    private var attached = false

    val bridgeAvailable: Boolean =
        provider.selectors != null &&
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    fun rebind(listener: Listener) {
        this.listener = listener
    }

    fun attach(bridgeTemplate: String) {
        check(!attached) { "controller is already attached" }
        attached = true
        harden(webView)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, provider.thirdPartyCookies)
        webView.webViewClient = Client()
        webView.webChromeClient = Chrome()
        if (bridgeAvailable) {
            WebViewCompat.addWebMessageListener(webView, BridgeScriptFactory.OBJECT_NAME, provider.allowedOrigins, BridgeListener())
            scriptHandler = WebViewCompat.addDocumentStartJavaScript(
                webView,
                BridgeScriptFactory.build(bridgeTemplate, provider),
                provider.allowedOrigins,
            )
        }
        webView.loadUrl(provider.checkUrl)
    }

    fun startCard(card: CardData) {
        check(attached) { "controller is not attached" }
        check(bridgeAvailable) { "bridge is unavailable for ${provider.id}" }
        require(card.providerId == provider.id)
        cardAwaitingFill = card
        val proxy = replyProxy ?: return
        val currentUrl = webView.url
        if (shouldReloadForNextCard(currentUrl, provider)) {
            if (!isSameDocumentHashChange(currentUrl, provider.checkUrl)) replyProxy = null
            webView.loadUrl(provider.checkUrl)
        } else {
            sendFill(proxy, card)
        }
    }

    /** Fills the form again on demand; a page that is still loading is filled once it reports ready. */
    fun refill(card: CardData) {
        check(attached) { "controller is not attached" }
        check(bridgeAvailable) { "bridge is unavailable for ${provider.id}" }
        require(card.providerId == provider.id)
        val proxy = replyProxy
        if (proxy != null) sendFill(proxy, card) else cardAwaitingFill = card
    }

    fun reload(card: CardData) {
        check(attached) { "controller is not attached" }
        require(card.providerId == provider.id)
        if (bridgeAvailable) cardAwaitingFill = card
        val currentUrl = webView.url
        if (needsReturnToCheckUrl(currentUrl, provider.checkUrl)) {
            if (!isSameDocumentHashChange(currentUrl, provider.checkUrl)) replyProxy = null
            webView.loadUrl(provider.checkUrl)
        } else {
            replyProxy = null
            if (currentUrl.isNullOrBlank() || currentUrl == "about:blank") {
                webView.loadUrl(provider.checkUrl)
            } else {
                webView.reload()
            }
        }
    }

    fun grabResult() {
        check(attached) { "controller is not attached" }
        val proxy = replyProxy
        if (proxy != null) {
            proxy.postMessage(BridgeScriptFactory.grabResultCommand())
        } else {
            webView.evaluateJavascript("window.__voucherCheckGrabResult && window.__voucherCheckGrabResult()", null)
        }
    }

    fun detach() {
        if (!attached) return
        attached = false
        webView.stopLoading()
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = WebChromeClient()
        scriptHandler?.remove()
        scriptHandler = null
        if (bridgeAvailable) WebViewCompat.removeWebMessageListener(webView, BridgeScriptFactory.OBJECT_NAME)
        replyProxy = null
        cardAwaitingFill = null
        listener = NoOpListener
    }

    private fun sendFill(proxy: JavaScriptReplyProxy, card: CardData) {
        proxy.postMessage(BridgeScriptFactory.fillCommand(provider, card))
    }

    private fun handle(message: PageMessage, proxy: JavaScriptReplyProxy) {
        when (message) {
            PageMessage.Ready -> {
                replyProxy = proxy
                cardAwaitingFill?.let { sendFill(proxy, it) }
            }
            is PageMessage.Filled -> cardAwaitingFill = null
            else -> Unit
        }
        listener.onPageMessage(message)
    }

    private inner class BridgeListener : WebViewCompat.WebMessageListener {
        override fun onPostMessage(
            view: WebView,
            message: WebMessageCompat,
            sourceOrigin: Uri,
            isMainFrame: Boolean,
            replyProxy: JavaScriptReplyProxy,
        ) {
            val text = message.data
            val parsed = try {
                BridgeCodec.decodePage(checkNotNull(text) { "binary bridge message" })
            } catch (_: SerializationException) {
                listener.onProtocolError()
                return
            } catch (_: IllegalStateException) {
                listener.onProtocolError()
                return
            }
            handle(parsed, replyProxy)
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            return when (NavigationPolicy.decide(url, request.isForMainFrame, provider)) {
                NavigationDecision.ALLOW -> false
                NavigationDecision.ASK_OPEN_EXTERNALLY -> {
                    listener.onExternalNavigationRequested(url)
                    true
                }
                NavigationDecision.BLOCK -> true
            }
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            if (NavigationPolicy.decide(request.url.toString(), request.isForMainFrame, provider) == NavigationDecision.ALLOW) {
                null
            } else {
                WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            replyProxy = null
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) listener.onLoadError(error.description.toString())
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            if (request.isForMainFrame && errorResponse.statusCode >= 400) listener.onLoadError("HTTP ${errorResponse.statusCode}")
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            listener.onProgress(newProgress)
        }
    }

    private object NoOpListener : Listener {
        override fun onProgress(percent: Int) = Unit
        override fun onPageMessage(message: PageMessage) = Unit
        override fun onProtocolError() = Unit
        override fun onLoadError(description: String) = Unit
        override fun onExternalNavigationRequested(url: String) = Unit
    }

    companion object {
        @SuppressLint("SetJavaScriptEnabled")
        @Suppress("DEPRECATION")
        fun harden(webView: WebView) {
            WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
            webView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                saveFormData = false
                safeBrowsingEnabled = true
                mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                mediaPlaybackRequiresUserGesture = true
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
            }
        }
    }
}

internal fun shouldReloadForNextCard(currentUrl: String?, provider: ProviderConfig): Boolean =
    provider.reloadOnNextCard || needsReturnToCheckUrl(currentUrl, provider.checkUrl)

internal fun needsReturnToCheckUrl(currentUrl: String?, checkUrl: String): Boolean {
    if (currentUrl.isNullOrBlank() || currentUrl == "about:blank") return false
    val current = runCatching { URI(currentUrl) }.getOrNull() ?: return true
    val target = runCatching { URI(checkUrl) }.getOrNull() ?: return false
    val sameOrigin = current.scheme.equals(target.scheme, ignoreCase = true) &&
        current.host.equals(target.host, ignoreCase = true) &&
        effectiveUriPort(current) == effectiveUriPort(target)
    val currentPath = current.path.orEmpty().ifEmpty { "/" }
    val targetPath = target.path.orEmpty().ifEmpty { "/" }
    if (!sameOrigin || currentPath != targetPath) return true
    val targetFragment = target.rawFragment.orEmpty()
    val currentFragment = current.rawFragment.orEmpty()
    return targetFragment.isNotEmpty() && currentFragment != targetFragment
}

internal fun isSameDocumentHashChange(currentUrl: String?, targetUrl: String): Boolean =
    currentUrl != null &&
        currentUrl.substringBefore('#') == targetUrl.substringBefore('#') &&
        currentUrl != targetUrl

private fun effectiveUriPort(uri: URI): Int =
    if (uri.port != -1) uri.port else if (uri.scheme.equals("https", ignoreCase = true)) 443 else -1
