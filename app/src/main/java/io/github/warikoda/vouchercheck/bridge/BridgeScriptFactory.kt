// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.provider.AutofillSelectors
import io.github.warikoda.vouchercheck.provider.ProviderConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BridgeConfig(val selectors: AutofillSelectors, val waitTimeoutMs: Int) {
    init {
        require(waitTimeoutMs > 0)
    }
}

object BridgeScriptFactory {
    const val OBJECT_NAME = "voucherCheckBridge"
    const val CONFIG_PLACEHOLDER = "\"__VC_CONFIG__\""
    const val DEFAULT_WAIT_TIMEOUT_MS = 15_000

    private val configJson = Json { encodeDefaults = true }

    fun configFor(provider: ProviderConfig, waitTimeoutMs: Int = DEFAULT_WAIT_TIMEOUT_MS): BridgeConfig =
        BridgeConfig(checkNotNull(provider.selectors) { "${provider.id} has no autofill selectors" }, waitTimeoutMs)

    fun build(template: String, provider: ProviderConfig, waitTimeoutMs: Int = DEFAULT_WAIT_TIMEOUT_MS): String {
        require(template.split(CONFIG_PLACEHOLDER).size == 2) { "bridge template needs exactly one $CONFIG_PLACEHOLDER" }
        return template.replace(CONFIG_PLACEHOLDER, configJson.encodeToString(configFor(provider, waitTimeoutMs)))
    }

    fun fillCommand(provider: ProviderConfig, card: CardData): String {
        val selectors = checkNotNull(provider.selectors) { "${provider.id} has no autofill selectors" }
        require(card.providerId == provider.id) { "card belongs to ${card.providerId}, not ${provider.id}" }
        val parts = listOfNotNull(card.part1, card.part2)
        require(parts.size == selectors.numberFields.size) { "card has ${parts.size} parts, form has ${selectors.numberFields.size}" }
        require((card.pin != null) == (selectors.pinField != null)) { "PIN presence does not match the form of ${provider.id}" }
        return BridgeCodec.encode(AppCommand.Fill(parts, card.pin))
    }

    fun grabResultCommand(): String = BridgeCodec.encode(AppCommand.GrabResult)
}
