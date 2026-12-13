// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class FastlaneMetadataTest {
    private val root = File(requireNotNull(System.getProperty("repoRoot")) { "repoRoot missing" })
    private val locales = listOf("en-US", "de-DE")

    @Test fun titleWithinLimit() = assertLength("title.txt", 30)

    @Test fun shortDescriptionWithinLimit() = assertLength("short_description.txt", 80)

    @Test fun fullDescriptionWithinLimit() = assertLength("full_description.txt", 4000)

    @Test fun changelogWithinLimit() = assertLength("changelogs/1.txt", 500)

    @Test fun fullDescriptionStatesNonAffiliation() {
        assertTrue(read("en-US", "full_description.txt").contains("Not affiliated with any listed retailer."))
        assertTrue(read("de-DE", "full_description.txt").contains("Nicht mit den genannten Händlern verbunden."))
    }

    private fun assertLength(name: String, limit: Int) {
        for (locale in locales) {
            val text = read(locale, name)
            val length = text.codePointCount(0, text.length)
            assertTrue("$locale/$name is blank", text.isNotBlank())
            assertTrue("$locale/$name has $length characters, limit $limit", length <= limit)
        }
    }

    private fun read(locale: String, name: String): String {
        val file = root.resolve("fastlane/metadata/android/$locale/$name")
        assertTrue("Missing metadata file: $locale/$name", file.isFile)
        return file.readText()
    }
}
