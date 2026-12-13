// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.bridge

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeMessagesTest {
    @Test fun decodesEveryPageMessage() {
        assertEquals(PageMessage.Ready, BridgeCodec.decodePage("""{"type":"ready"}"""))
        assertEquals(PageMessage.Filled(3), BridgeCodec.decodePage("""{"type":"filled","fieldCount":3}"""))
        assertEquals(
            PageMessage.MissingFields(listOf("#cardNumber1", "#pin")),
            BridgeCodec.decodePage("""{"type":"missing_fields","selectors":["#cardNumber1","#pin"]}"""),
        )
        assertEquals(PageMessage.NoResult, BridgeCodec.decodePage("""{"type":"no_result"}"""))
        assertEquals(
            PageMessage.ErrorDetected("Ungültige Kartennummer oder PIN"),
            BridgeCodec.decodePage("""{"type":"error_detected","text":"Ungültige Kartennummer oder PIN"}"""),
        )
    }

    @Test fun decodesResultWithAndWithoutOptionalFields() {
        assertEquals(
            PageMessage.ResultDetected("25,00 €", "Aktiv", "31.12.2027", ResultTrigger.MUTATION),
            BridgeCodec.decodePage(
                """{"type":"result_detected","balance":"25,00 €","status":"Aktiv","expiry":"31.12.2027","trigger":"mutation"}""",
            ),
        )
        assertEquals(
            PageMessage.ResultDetected("1,00 €", null, null, ResultTrigger.MANUAL),
            BridgeCodec.decodePage("""{"type":"result_detected","balance":"1,00 €","status":null,"expiry":null,"trigger":"manual"}"""),
        )
    }

    @Test fun unknownMessageTypeThrows() {
        assertThrows(SerializationException::class.java) { BridgeCodec.decodePage("""{"type":"result"}""") }
    }

    @Test fun missingTypeAndMalformedJsonThrow() {
        assertThrows(SerializationException::class.java) { BridgeCodec.decodePage("""{"fieldCount":1}""") }
        assertThrows(SerializationException::class.java) { BridgeCodec.decodePage("ready") }
    }

    @Test fun unknownFieldsAndTriggersThrow() {
        assertThrows(SerializationException::class.java) { BridgeCodec.decodePage("""{"type":"ready","extra":1}""") }
        assertThrows(SerializationException::class.java) {
            BridgeCodec.decodePage("""{"type":"result_detected","balance":"1,00 €","trigger":"load"}""")
        }
    }

    @Test fun encodesFillWithDiscriminator() {
        assertEquals(
            """{"type":"fill","parts":["123456","12345678901234"],"pin":"4242"}""",
            BridgeCodec.encode(AppCommand.Fill(listOf("123456", "12345678901234"), "4242")),
        )
        assertEquals("""{"type":"fill","parts":["80000120123456789012"]}""", BridgeCodec.encode(AppCommand.Fill(listOf("80000120123456789012"))))
    }

    @Test fun encodesGrabResult() {
        assertEquals("""{"type":"grab_result"}""", BridgeCodec.encode(AppCommand.GrabResult))
    }

    @Test fun fillRejectsEmptyOrBlankValues() {
        assertThrows(IllegalArgumentException::class.java) { AppCommand.Fill(emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { AppCommand.Fill(listOf(" ")) }
        assertThrows(IllegalArgumentException::class.java) { AppCommand.Fill(listOf("1234"), "") }
    }

    @Test fun fillToStringNeverRevealsCardData() {
        val text = AppCommand.Fill(listOf("013900000000000043"), "4242").toString()
        assertEquals("Fill(parts=1, pin=****)", text)
        assertFalse(text.contains("0139") || text.contains("4242"))
        assertTrue(AppCommand.Fill(listOf("1234")).toString().contains("pin=none"))
    }
}
