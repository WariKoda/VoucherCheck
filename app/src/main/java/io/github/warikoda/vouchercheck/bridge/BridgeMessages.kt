// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class ResultTrigger {
    @SerialName("mutation") MUTATION,
    @SerialName("manual") MANUAL,
}

@Serializable
sealed interface PageMessage {
    @Serializable @SerialName("ready")
    data object Ready : PageMessage

    @Serializable @SerialName("filled")
    data class Filled(val fieldCount: Int) : PageMessage

    @Serializable @SerialName("missing_fields")
    data class MissingFields(val selectors: List<String>) : PageMessage

    @Serializable @SerialName("result_detected")
    data class ResultDetected(
        val balance: String,
        val status: String? = null,
        val expiry: String? = null,
        val trigger: ResultTrigger,
    ) : PageMessage

    @Serializable @SerialName("no_result")
    data object NoResult : PageMessage

    @Serializable @SerialName("error_detected")
    data class ErrorDetected(val text: String) : PageMessage
}

@Serializable
sealed interface AppCommand {
    @Serializable @SerialName("fill")
    data class Fill(val parts: List<String>, val pin: String? = null) : AppCommand {
        init {
            require(parts.isNotEmpty() && parts.none(String::isBlank))
            require(pin == null || pin.isNotBlank())
        }

        override fun toString(): String = "Fill(parts=${parts.size}, pin=${if (pin == null) "none" else "****"})"
    }

    @Serializable @SerialName("grab_result")
    data object GrabResult : AppCommand
}

object BridgeCodec {
    private val json = Json {
        classDiscriminator = "type"
        ignoreUnknownKeys = false
    }

    fun decodePage(text: String): PageMessage = json.decodeFromString(PageMessage.serializer(), text)

    fun encode(command: AppCommand): String = json.encodeToString(AppCommand.serializer(), command)
}
