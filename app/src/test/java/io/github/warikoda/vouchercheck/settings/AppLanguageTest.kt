// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {
    @Test fun autoHasNoTagSoItClearsTheApplicationLocales() {
        assertEquals("", AppLanguage.AUTO.languageTags)
        assertEquals("en", AppLanguage.EN.languageTags)
        assertEquals("de", AppLanguage.DE.languageTags)
    }
}
