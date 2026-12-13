// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import android.os.SystemClock
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.provider.ProviderConfig
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class BridgeScriptInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val messages = LinkedBlockingQueue<PageMessage>()
    private val seen = mutableListOf<PageMessage>()

    @Volatile private var replyProxy: JavaScriptReplyProxy? = null
    private var webView: WebView? = null

    @Before fun requireBridgeFeatures() {
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
    }

    @After fun destroyWebView() {
        webView?.let { view -> instrumentation.runOnMainSync { view.destroy() } }
    }

    @Test fun lidlSingleFieldAutofillReachesTheFrameworkModel() {
        openFixture(ProviderId.LIDL, "lidl_like.html")
        await<PageMessage.Ready>()

        send(BridgeScriptFactory.fillCommand(provider(ProviderId.LIDL, "lidl_like.html"), lidlCard))

        assertEquals(PageMessage.Filled(2), await<PageMessage.Filled>())
        assertEquals(LIDL_NUMBER, text("document.querySelector('.AGiftyBalanceCheck__input-card-number input').value"))
        assertEquals(LIDL_PIN, text("document.querySelector('.AGiftyBalanceCheck__input-pin input').value"))
        assertEquals(LIDL_NUMBER, text("window.__fixture.model.card"))
        assertEquals(LIDL_PIN, text("window.__fixture.model.pin"))
    }

    @Test fun edekaSplitFieldsAreFilledAndSaldoRouteResultIsExtracted() {
        openFixture(ProviderId.EDEKA, "edeka_like.html")
        await<PageMessage.Ready>()

        send(BridgeScriptFactory.fillCommand(provider(ProviderId.EDEKA, "edeka_like.html"), edekaCard))

        assertEquals(PageMessage.Filled(3), await<PageMessage.Filled>())
        assertEquals("123456", text("document.getElementById('cardNumber1').value"))
        assertEquals("12345678901234", text("document.getElementById('cardNumber2').value"))
        assertEquals("4242", text("document.getElementById('pin').value"))

        humanClicksVerify()

        assertEquals(
            PageMessage.ResultDetected("25,00 €", "Aktiv", "31.12.2027", ResultTrigger.MUTATION),
            await<PageMessage.ResultDetected>(),
        )
        assertEquals("#/saldo", text("location.hash"))
    }

    @Test fun nativeValueSetterFiresBubblingInputAndChangeEvents() {
        openFixture(ProviderId.LIDL, "lidl_like.html?instrument=1")
        await<PageMessage.Ready>()

        send(BridgeScriptFactory.fillCommand(provider(ProviderId.LIDL, "lidl_like.html?instrument=1"), lidlCard))
        await<PageMessage.Filled>()

        val fixture = fixture()
        assertEquals("one bubbling input event per filled field", 2, fixture.getValue("bubbledInputs").jsonPrimitive.int)
        assertEquals("one bubbling change event per filled field", 2, fixture.getValue("bubbledChanges").jsonPrimitive.int)
        assertEquals("el.value must not be assigned directly", 0, fixture.getValue("directAssignments").jsonPrimitive.int)
        assertEquals(LIDL_NUMBER, text("window.__fixture.model.card"))
    }

    @Test fun missingFieldsAreReportedForTheCopyBarFallback() {
        openFixture(ProviderId.LIDL, "lidl_like.html?nofields=1", waitTimeoutMs = 500)

        val missing = await<PageMessage.MissingFields>()

        assertEquals(
            listOf(
                ".AGiftyBalanceCheck__input-card-number input",
                ".AGiftyBalanceCheck__input-pin input",
            ),
            missing.selectors,
        )
        assertFalse(seen.any { it is PageMessage.Ready || it is PageMessage.Filled })
    }

    @Test fun validationErrorIsReportedAfterTheUserSubmits() {
        openFixture(ProviderId.EDEKA, "edeka_like.html?error=1")
        await<PageMessage.Ready>()
        send(BridgeScriptFactory.fillCommand(provider(ProviderId.EDEKA, "edeka_like.html?error=1"), edekaCard))
        await<PageMessage.Filled>()

        humanClicksVerify()

        assertEquals(PageMessage.ErrorDetected("Ungültige Kartennummer oder PIN"), await<PageMessage.ErrorDetected>())
    }

    @Test fun manualGrabExtractsTheVisibleResultButStaleResultIsNotReportedAutomatically() {
        openFixture(ProviderId.LIDL, "lidl_like.html?prefilled=1")
        await<PageMessage.Ready>()
        assertNoMessage<PageMessage.ResultDetected>(forMs = 1_500)

        send(BridgeScriptFactory.grabResultCommand())

        assertEquals(
            PageMessage.ResultDetected("12,34 €", "Aktiv", "31.12.2027", ResultTrigger.MANUAL),
            await<PageMessage.ResultDetected>(),
        )
    }

    @Test fun captchaElementsAreNeverReadWrittenOrTouched() {
        openFixture(ProviderId.EDEKA, "edeka_like.html")
        await<PageMessage.Ready>()
        send(BridgeScriptFactory.fillCommand(provider(ProviderId.EDEKA, "edeka_like.html"), edekaCard))
        await<PageMessage.Filled>()
        send(BridgeScriptFactory.grabResultCommand())
        await<PageMessage.NoResult>()
        val captchaValuesBeforeSaldo = listOf(rawInputValue("captchaInput"), rawInputValue("captchaInput2"))
        humanClicksVerify()
        await<PageMessage.ResultDetected>()
        assertEquals(listOf("", ""), captchaValuesBeforeSaldo)

        val fixture = fixture()
        listOf("captchaTouches", "captchaReads", "captchaWrites", "captchaWidgetTextReads").forEach {
            assertEquals(it, 0, fixture.getValue(it).jsonPrimitive.int)
        }
    }

    @Test fun submitButtonAndFormSubmitNeverFireAutomatically() {
        openFixture(ProviderId.EDEKA, "edeka_like.html")
        await<PageMessage.Ready>()
        send(BridgeScriptFactory.fillCommand(provider(ProviderId.EDEKA, "edeka_like.html"), edekaCard))
        await<PageMessage.Filled>()
        send(BridgeScriptFactory.grabResultCommand())
        await<PageMessage.NoResult>()
        SystemClock.sleep(1_500)

        val fixture = fixture()
        listOf("verifyClicks", "programmaticClicks", "submits", "formSubmitCalls").forEach {
            assertEquals(it, 0, fixture.getValue(it).jsonPrimitive.int)
        }
        assertEquals("", text("location.hash"))
        assertTrue(seen.none { it is PageMessage.ResultDetected || it is PageMessage.ErrorDetected })
    }

    @Test fun hydrationThatMountsFreshEmptyInputsIsRecoveredAfterTheFill() {
        openFixture(ProviderId.LIDL, "lidl_like.html?hydrate=1")
        await<PageMessage.Ready>()

        send(BridgeScriptFactory.fillCommand(provider(ProviderId.LIDL, "lidl_like.html?hydrate=1"), lidlCard))
        await<PageMessage.Filled>()

        awaitText("String(window.__fixture.hydrations)", "1")
        // The fixture's own synthetic input events must not count as a user edit that cancels the recovery.
        awaitText("window.__fixture.model.card", LIDL_NUMBER)
        awaitText("window.__fixture.model.pin", LIDL_PIN)
        assertEquals(LIDL_NUMBER, text("document.querySelector('.AGiftyBalanceCheck__input-card-number input').value"))
        assertEquals(LIDL_PIN, text("document.querySelector('.AGiftyBalanceCheck__input-pin input').value"))
    }

    @Test fun identicalBalanceIsReportedAgainOnceTheOldResultHasDisappeared() {
        openFixture(ProviderId.LIDL, "lidl_like.html?prefilled=1&rerender=1")
        await<PageMessage.Ready>()
        send(BridgeScriptFactory.fillCommand(provider(ProviderId.LIDL, "lidl_like.html?prefilled=1&rerender=1"), lidlCard))
        await<PageMessage.Filled>()
        assertNoMessage<PageMessage.ResultDetected>(forMs = 500)

        humanClicks("#check")

        assertEquals(
            PageMessage.ResultDetected("12,34 €", "Aktiv", "31.12.2027", ResultTrigger.MUTATION),
            await<PageMessage.ResultDetected>(),
        )
    }

    @Test fun autofillDispatchesFocusEventsAfterDomContentLoaded() {
        openFixture(ProviderId.LIDL, "lidl_like.html?instrument=1")
        await<PageMessage.Ready>()

        send(BridgeScriptFactory.fillCommand(provider(ProviderId.LIDL, "lidl_like.html?instrument=1"), lidlCard))
        await<PageMessage.Filled>()

        val fixture = fixture()
        assertTrue("expected >= 2 bubbling focusin events", fixture.getValue("bubbledFocusIns").jsonPrimitive.int >= 2)
        assertTrue("expected >= 2 bubbling focusout events", fixture.getValue("bubbledFocusOuts").jsonPrimitive.int >= 2)
        assertEquals(1, fixture.getValue("formFocusinBeforeClick").jsonPrimitive.int)
        assertEquals(0, fixture.getValue("checkClicks").jsonPrimitive.int)
        assertEquals(0, fixture.getValue("submits").jsonPrimitive.int)
    }

    private val lidlCard = CardData(ProviderId.LIDL, LIDL_NUMBER, null, LIDL_PIN)
    private val edekaCard = CardData(ProviderId.EDEKA, "123456", "12345678901234", "4242")

    private fun provider(id: ProviderId, page: String): ProviderConfig =
        ProviderRegistry[id].copy(checkUrl = "$ORIGIN/assets/fixtures/$page", allowedOrigins = setOf(ORIGIN))

    private fun openFixture(id: ProviderId, page: String, waitTimeoutMs: Int = BridgeScriptFactory.DEFAULT_WAIT_TIMEOUT_MS) {
        val provider = provider(id, page)
        val template = instrumentation.targetContext.assets.open("bridge.js").use { it.readBytes().decodeToString() }
        val script = BridgeScriptFactory.build(template, provider, waitTimeoutMs)
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(instrumentation.context))
            .build()
        instrumentation.runOnMainSync {
            val view = WebView(instrumentation.targetContext)
            webView = view
            view.settings.javaScriptEnabled = true
            view.measure(1080, 1920)
            view.layout(0, 0, 1080, 1920)
            view.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    loader.shouldInterceptRequest(request.url)
            }
            WebViewCompat.addWebMessageListener(view, BridgeScriptFactory.OBJECT_NAME, setOf(ORIGIN)) { _, message, _, _, proxy ->
                val parsed = BridgeCodec.decodePage(checkNotNull(message.data))
                if (parsed == PageMessage.Ready) replyProxy = proxy
                messages.add(parsed)
            }
            WebViewCompat.addDocumentStartJavaScript(view, script, setOf(ORIGIN))
            view.loadUrl(provider.checkUrl)
        }
    }

    private fun send(command: String) {
        val proxy = checkNotNull(replyProxy) { "page never reported ready" }
        instrumentation.runOnMainSync { proxy.postMessage(command) }
    }

    private fun humanClicksVerify() = humanClicks(".verify-button")

    private fun humanClicks(selector: String) {
        evaluate(
            "document.querySelector('$selector').dispatchEvent(" +
                "new MouseEvent('click', {bubbles: true, cancelable: true, view: window}))",
        )
    }

    private fun awaitText(script: String, expected: String, timeoutMs: Long = 8_000) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var actual = text(script)
        while (actual != expected && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(100)
            actual = text(script)
        }
        assertEquals(script, expected, actual)
    }

    private inline fun <reified T : PageMessage> await(timeoutMs: Long = 10_000): T {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (true) {
            val remaining = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
            val message = messages.poll(remaining, TimeUnit.MILLISECONDS)
                ?: throw AssertionError("timed out waiting for ${T::class.simpleName}; seen $seen")
            seen += message
            if (message is T) return message
        }
    }

    private inline fun <reified T : PageMessage> assertNoMessage(forMs: Long) {
        SystemClock.sleep(forMs)
        while (true) messages.poll()?.let(seen::add) ?: break
        assertTrue("unexpected ${T::class.simpleName} in $seen", seen.none { it is T })
    }

    private fun evaluate(script: String): JsonElement {
        val latch = CountDownLatch(1)
        var raw: String? = null
        instrumentation.runOnMainSync {
            checkNotNull(webView).evaluateJavascript(script) {
                raw = it
                latch.countDown()
            }
        }
        assertTrue("evaluateJavascript timed out", latch.await(10, TimeUnit.SECONDS))
        return Json.parseToJsonElement(checkNotNull(raw))
    }

    private fun text(script: String): String = evaluate(script).jsonPrimitive.content

    private fun fixture() = evaluate("window.__fixture").jsonObject

    private fun rawInputValue(id: String): String =
        text("Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').get.call(document.getElementById('$id'))")

    private companion object {
        const val ORIGIN = "https://appassets.androidplatform.net"
        const val LIDL_NUMBER = "013900000000000043"
        const val LIDL_PIN = "1234"
    }
}
