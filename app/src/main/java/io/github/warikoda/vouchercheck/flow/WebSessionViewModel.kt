// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.flow

import androidx.lifecycle.ViewModel
import io.github.warikoda.vouchercheck.bridge.WebViewHolder

/**
 * Outlives activity recreation (e.g. a language change) while the WebView holder does not, so the
 * flow ViewModel always wipes through the live holder and a recreation never repeats the cold-start wipe.
 */
class WebSessionViewModel : ViewModel() {
    private var holder: WebViewHolder? = null
    private var coldStartWiped = false

    fun attach(holder: WebViewHolder) {
        this.holder = holder
        if (!coldStartWiped) {
            holder.clearAllSessionData()
            coldStartWiped = true
        }
    }

    fun detach(holder: WebViewHolder) {
        if (this.holder === holder) this.holder = null
        holder.destroy()
    }

    fun wipe() {
        checkNotNull(holder) { "no WebView holder is attached" }.clearAllSessionData()
    }
}
