package io.github.warikoda.vouchercheck.settings

import kotlinx.serialization.Serializable

@Serializable
enum class AppLanguage(val languageTags: String) {
    AUTO(""),
    EN("en"),
    DE("de"),
}
