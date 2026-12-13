// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.provider.AutofillSelectors
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BridgeScriptFactoryTest {
    private val repoRoot = File(System.getProperty("repoRoot") ?: error("repoRoot missing"))
    private val template = File(repoRoot, "app/src/main/assets/bridge.js").readText()
    private val lidl = ProviderRegistry[ProviderId.LIDL]
    private val edeka = ProviderRegistry[ProviderId.EDEKA]
    private val budni = ProviderRegistry[ProviderId.BUDNI]

    private fun configLiteral(script: String): String {
        val start = script.indexOf("const CONFIG = ") + "const CONFIG = ".length
        return script.substring(start, script.indexOf(";\n", start))
    }

    @Test fun placeholderIsReplacedByTheProviderConfig() {
        val script = BridgeScriptFactory.build(template, edeka, waitTimeoutMs = 500)
        assertFalse(script.contains(BridgeScriptFactory.CONFIG_PLACEHOLDER))
        assertEquals(
            BridgeScriptFactory.configFor(edeka, 500),
            Json.decodeFromString<BridgeConfig>(configLiteral(script)),
        )
    }

    @Test fun hostileSelectorsStayInsideTheJsonLiteral() {
        val hostile = "\"};alert(1);//\\\"</script>\u2028"
        val provider = ProviderRegistry[ProviderId.WOOLWORTH].copy(
            selectors = AutofillSelectors(numberFields = listOf(hostile), errors = listOf(hostile)),
        )
        val script = BridgeScriptFactory.build("const CONFIG = \"__VC_CONFIG__\";\nrun(CONFIG);", provider)
        val config = Json.decodeFromString<BridgeConfig>(configLiteral(script))
        assertEquals(listOf(hostile), config.selectors.numberFields)
        assertEquals(2, script.lines().size)
    }

    @Test fun templateWithoutOrWithRepeatedPlaceholderIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { BridgeScriptFactory.build("run();", lidl) }
        val twice = "${BridgeScriptFactory.CONFIG_PLACEHOLDER}${BridgeScriptFactory.CONFIG_PLACEHOLDER}"
        assertThrows(IllegalArgumentException::class.java) { BridgeScriptFactory.build(twice, lidl) }
    }

    @Test fun copyBarOnlyProviderHasNoScript() {
        val action = ProviderRegistry[ProviderId.ACTION]
        assertThrows(IllegalStateException::class.java) { BridgeScriptFactory.build(template, action) }
    }

    @Test fun builtScriptNeverContainsCardData() {
        val script = BridgeScriptFactory.build(template, lidl)
        assertFalse(script.contains("013900000000000043"))
        assertFalse(script.contains("4242"))
    }

    @Test fun fillCommandCarriesSingleNumberAndPin() {
        val card = CardData(ProviderId.LIDL, "013900000000000043", null, "4242")
        assertEquals(
            """{"type":"fill","parts":["013900000000000043"],"pin":"4242"}""",
            BridgeScriptFactory.fillCommand(lidl, card),
        )
    }

    @Test fun fillCommandCarriesSplitNumberAndPin() {
        val card = CardData(ProviderId.EDEKA, "123456", "12345678901234", "4242")
        assertEquals(
            """{"type":"fill","parts":["123456","12345678901234"],"pin":"4242"}""",
            BridgeScriptFactory.fillCommand(edeka, card),
        )
    }

    @Test fun fillCommandForPinlessSplitCardOmitsPin() {
        val card = CardData(ProviderId.BUDNI, "12345", "12345678901234", null)
        assertEquals("""{"type":"fill","parts":["12345","12345678901234"]}""", BridgeScriptFactory.fillCommand(budni, card))
    }

    @Test fun fillCommandRejectsMismatchingCards() {
        assertThrows(IllegalArgumentException::class.java) {
            BridgeScriptFactory.fillCommand(edeka, CardData(ProviderId.LIDL, "013900000000000043", null, "4242"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BridgeScriptFactory.fillCommand(edeka, CardData(ProviderId.EDEKA, "123456", null, "4242"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BridgeScriptFactory.fillCommand(edeka, CardData(ProviderId.EDEKA, "123456", "12345678901234", null))
        }
    }

    @Test fun grabResultCommandIsFixed() {
        assertEquals("""{"type":"grab_result"}""", BridgeScriptFactory.grabResultCommand())
    }

    @Test fun assetHasOnePlaceholderAndTheDocumentedEntryPoints() {
        assertEquals(1, template.split(BridgeScriptFactory.CONFIG_PLACEHOLDER).size - 1)
        assertTrue(template.startsWith("// SPDX-License-Identifier: GPL-3.0-or-later"))
        assertTrue(template.contains("window.${BridgeScriptFactory.OBJECT_NAME}"))
        assertTrue(template.contains("window.__voucherCheckGrabResult"))
        assertTrue(template.contains("Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, \"value\")"))
    }

    @Test fun assetNeverSubmitsClicksLogsOrCallsNetworkApis() {
        listOf(
            "console.", ".click(", ".submit(", "requestSubmit", "dispatchEvent(new MouseEvent", "fetch(", "XMLHttpRequest",
            "sendBeacon", ".focus(", "eval(", "new Function", "localStorage", "sessionStorage", "document.cookie",
        ).forEach { assertFalse("bridge.js contains $it", template.contains(it)) }
    }

    @Test fun assetNeverTargetsCaptchaWidgetsByName() {
        listOf("captchaInput", "captchaInput2", ".frc-captcha", "captcha.php", "recaptcha-widget").forEach {
            assertFalse("bridge.js targets $it", template.contains(it))
        }
    }
}
