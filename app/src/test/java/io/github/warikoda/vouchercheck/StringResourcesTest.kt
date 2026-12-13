// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StringResourcesTest {
    private val repoRoot = File(checkNotNull(System.getProperty("repoRoot")))
    private val resDir = File(repoRoot, "app/src/main/res")
    private val sourceDir = File(repoRoot, "app/src/main/java")
    private val stringPattern = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
    private val pluralsPattern = Regex("""<plurals\s+name="([^"]+)"[^>]*>(.*?)</plurals>""", RegexOption.DOT_MATCHES_ALL)
    private val itemPattern = Regex("""<item\s+quantity="([^"]+)"[^>]*>(.*?)</item>""", RegexOption.DOT_MATCHES_ALL)
    private val languages = listOf("values", "values-de")

    private fun text(dir: String) = File(resDir, "$dir/strings.xml").readText()

    private fun strings(dir: String): Map<String, String> =
        stringPattern.findAll(text(dir)).associate { it.groupValues[1] to it.groupValues[2] }

    private fun plurals(dir: String): Map<String, Map<String, String>> =
        pluralsPattern.findAll(text(dir)).associate { plural ->
            plural.groupValues[1] to itemPattern.findAll(plural.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2] }
        }

    private fun placeholders(text: String) = Regex("""%\d\$[sd]""").findAll(text).map { it.value }.sorted().toList()

    private fun kotlinSources(vararg packages: String): List<File> =
        packages.flatMap { File(sourceDir, "io/github/warikoda/vouchercheck/$it").walkTopDown().filter { f -> f.extension == "kt" }.toList() }

    @Test fun englishAndGermanDefineTheSameKeys() {
        assertEquals(strings("values").keys, strings("values-de").keys)
    }

    @Test fun englishAndGermanDefineTheSamePluralsAndQuantities() {
        val english = plurals("values")
        val german = plurals("values-de")
        assertTrue("no plurals defined", english.isNotEmpty())
        assertEquals(english.keys, german.keys)
        for ((name, items) in english) {
            assertEquals("quantities of $name", setOf("one", "other"), items.keys)
            assertEquals("quantities of $name (de)", items.keys, german.getValue(name).keys)
        }
    }

    @Test fun translationsKeepTheFormatPlaceholders() {
        val english = strings("values")
        for ((key, german) in strings("values-de")) {
            assertEquals("placeholders of $key", placeholders(english.getValue(key)), placeholders(german))
        }
        val englishPlurals = plurals("values")
        for ((name, items) in plurals("values-de")) {
            for ((quantity, german) in items) {
                assertEquals("placeholders of $name/$quantity", placeholders(englishPlurals.getValue(name).getValue(quantity)), placeholders(german))
            }
        }
    }

    @Test fun noStringIsBlank() {
        for (dir in languages) {
            for ((key, value) in strings(dir)) assertTrue("$dir/$key is blank", value.isNotBlank())
            for ((name, items) in plurals(dir)) {
                for ((quantity, value) in items) assertTrue("$dir/$name/$quantity is blank", value.isNotBlank())
            }
        }
    }

    @Test fun everyStringAndPluralUsedInCodeIsDefinedInBothLanguages() {
        val used = kotlinSources("", "ui", "scan", "settings", "flow", "bridge", "security").distinct()
            .map { it.readText() }
        val stringKeys = used.flatMap { Regex("""R\.string\.(\w+)""").findAll(it).map { m -> m.groupValues[1] }.toList() }.toSet()
        val pluralKeys = used.flatMap { Regex("""R\.plurals\.(\w+)""").findAll(it).map { m -> m.groupValues[1] }.toList() }.toSet()
        assertTrue(stringKeys.isNotEmpty())
        for (dir in languages) {
            assertEquals("strings missing in $dir", emptySet<String>(), stringKeys - strings(dir).keys)
            assertEquals("plurals missing in $dir", emptySet<String>(), pluralKeys - plurals(dir).keys)
        }
    }

    @Test fun composablesDoNotHardcodeUserFacingText() {
        val literalText = Regex("""\bText\(\s*"|contentDescription\s*=\s*"|label\s*=\s*"|title\s*=\s*"""")
        val files = kotlinSources("ui", "scan")
        assertTrue("no composables found", files.size >= 8)
        for (file in files) {
            assertTrue("hardcoded copy in ${file.name}", literalText.find(file.readText()) == null)
        }
    }

    @Test fun disclaimerMatchesTheDesignText() {
        assertEquals(
            "Not affiliated with any listed retailer. No card numbers or PINs are stored on this device.",
            strings("values").getValue("settings_disclaimer"),
        )
    }

    @Test fun noticeStringsCoverEveryProjectInTheNoticeFile() {
        val names = File(repoRoot, "NOTICE").readLines()
            .filter { it.startsWith("- ") }
            .map { it.removePrefix("- ").takeWhile { c -> c.isLetterOrDigit() || c == '-' || c == '_' } }
        assertTrue(names.isNotEmpty())
        for (dir in languages) {
            val notices = strings(dir).filterKeys { it.startsWith("notice_") }.values.joinToString("\n")
            for (name in names) assertTrue("$dir notices miss $name", name in notices)
        }
    }
}
