// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import io.github.warikoda.vouchercheck.card.CardData

class SensitiveClipboard(
    context: Context,
    private val handler: Handler = Handler(Looper.getMainLooper()),
) {
    private val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
    private val autoClear = Runnable { clearIfOwned() }

    fun copyNumberPart(card: CardData, index: Int) {
        copy(listOfNotNull(card.part1, card.part2)[index])
    }

    fun copyFullNumber(card: CardData) = copy(card.number)

    fun copyPin(card: CardData) = copy(checkNotNull(card.pin) { "card has no PIN" })

    fun clearIfOwned() {
        handler.removeCallbacks(autoClear)
        if (clipboard.primaryClipDescription?.label?.toString() != CLIP_LABEL) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            clipboard.clearPrimaryClip()
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText(CLIP_LABEL, ""))
        }
    }

    private fun copy(text: String) {
        require(text.isNotEmpty())
        val clip = ClipData.newPlainText(CLIP_LABEL, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        clipboard.setPrimaryClip(clip)
        handler.removeCallbacks(autoClear)
        handler.postDelayed(autoClear, AUTO_CLEAR_MS)
    }

    private companion object {
        const val CLIP_LABEL = "VoucherCheck"
        const val AUTO_CLEAR_MS = 60_000L
    }
}
