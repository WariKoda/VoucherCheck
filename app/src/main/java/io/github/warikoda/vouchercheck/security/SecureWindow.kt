// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.security

import android.app.Activity
import android.view.WindowManager
import io.github.warikoda.vouchercheck.flow.AppRoute

fun shouldEnableFlagSecure(route: AppRoute, flagSecureEnabled: Boolean): Boolean =
    flagSecureEnabled && (route is AppRoute.Scanner || route is AppRoute.Check)

fun applySecureWindowFlag(activity: Activity, enabled: Boolean) {
    if (enabled) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    } else {
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
