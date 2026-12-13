// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StringResourcesTest {
    private val resDir = File(checkNotNull(System.getProperty("repoRoot")), "app/src/main/res")
    private val keyPattern = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)

    private fun strings(dir: String): Map<String, String> =
        keyPattern.findAll(File(resDir, "$dir/strings.xml").readText()).associate { it.groupValues[1] to it.groupValues[2] }

    private fun placeholders(text: String) = Regex("""%\d\$[sd]""").findAll(text).map { it.value }.sorted().toList()

    @Test fun englishAndGermanDefineTheSameKeys() {
        assertEquals(strings("values").keys, strings("values-de").keys)
    }

    @Test fun translationsKeepTheFormatPlaceholders() {
        val english = strings("values")
        for ((key, german) in strings("values-de")) {
            assertEquals("placeholders of $key", placeholders(english.getValue(key)), placeholders(german))
        }
    }

    @Test fun noStringIsBlank() {
        for (dir in listOf("values", "values-de")) {
            for ((key, value) in strings(dir)) assertTrue("$dir/$key is blank", value.isNotBlank())
        }
    }
}
