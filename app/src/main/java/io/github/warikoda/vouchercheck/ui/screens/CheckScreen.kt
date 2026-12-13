// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.bridge.AutofillState
import io.github.warikoda.vouchercheck.bridge.CheckPageState
import io.github.warikoda.vouchercheck.bridge.CheckWebViewController
import io.github.warikoda.vouchercheck.bridge.PageMessage
import io.github.warikoda.vouchercheck.bridge.WebViewHolder
import io.github.warikoda.vouchercheck.flow.AppRoute
import io.github.warikoda.vouchercheck.flow.CheckStepState
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import io.github.warikoda.vouchercheck.security.SensitiveClipboard
import io.github.warikoda.vouchercheck.ui.CheckStatus
import io.github.warikoda.vouchercheck.ui.theme.statusColors
import io.github.warikoda.vouchercheck.ui.theme.tabular
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckScreen(
    route: AppRoute.Check,
    webViewHolder: WebViewHolder,
    clipboard: SensitiveClipboard,
    onStepChange: (CheckStepState) -> Unit,
    onResult: (balance: String, status: String?, expiry: String?) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val provider = ProviderRegistry[route.capture.providerId]
    val card = route.capture

    var page by remember(route.checkId) { mutableStateOf(CheckPageState.initial(provider)) }
    var controller by remember(route.checkId) { mutableStateOf<CheckWebViewController?>(null) }
    var externalUrl by remember(route.checkId) { mutableStateOf<String?>(null) }
    var copyBarRequested by remember(route.checkId) { mutableStateOf(false) }
    var manualOpen by remember(route.checkId) { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val noBrowser = stringResource(R.string.external_no_browser)
    val copiedMessage = stringResource(R.string.copy_done)
    val latestOnResult by rememberUpdatedState(onResult)
    val latestOnStep by rememberUpdatedState(onStepChange)

    DisposableEffect(route.checkId) {
        var active = true
        val listener = object : CheckWebViewController.Listener {
            override fun onProgress(percent: Int) {
                if (active) page = page.withProgress(percent)
            }

            override fun onPageMessage(message: PageMessage) {
                if (!active) return
                if (message == PageMessage.Ready) page = page.copy(loadError = null)
                page = page.withMessage(message, card)
                if (message is PageMessage.ResultDetected) latestOnResult(message.balance, message.status, message.expiry)
            }

            override fun onProtocolError() {
                if (active) page = page.bridgeUnavailable()
            }

            override fun onLoadError(description: String) {
                if (active) page = page.withLoadError(description)
            }

            override fun onExternalNavigationRequested(url: String) {
                if (active) externalUrl = url
            }
        }
        val created = webViewHolder.controllerFor(provider, listener)
        controller = created
        if (created.bridgeAvailable) created.startCard(card) else page = page.bridgeUnavailable()
        onDispose {
            active = false
            clipboard.clearIfOwned()
        }
    }

    LaunchedEffect(page.step) { latestOnStep(page.step) }

    val copyBarForced = page.step.showCopyBar(provider.verification)
    val status = CheckStatus.of(page, provider)

    Scaffold(
        modifier = modifier.imePadding(),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(provider.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            card.maskedNumber,
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    IconButton(onClick = {
                        page = page.forReload()
                        controller?.reload(card) ?: webViewHolder.webView.loadUrl(provider.checkUrl)
                    }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.check_reload))
                    }
                    IconToggleButton(
                        checked = copyBarForced || copyBarRequested,
                        onCheckedChange = { copyBarRequested = it },
                        enabled = !copyBarForced,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_content_copy),
                            contentDescription = stringResource(
                                if (copyBarForced || copyBarRequested) R.string.check_copy_bar_hide else R.string.check_copy_bar_show,
                            ),
                        )
                    }
                },
            )
        },
        bottomBar = {
            CheckBottomBar(
                grabEnabled = controller?.bridgeAvailable == true,
                onGrab = { controller?.grabResult() },
                onEnterManually = { manualOpen = true },
            )
        },
    ) { innerPadding ->
        Column(Modifier.padding(innerPadding).fillMaxSize()) {
            if (status is CheckStatus.Loading) {
                LinearProgressIndicator(progress = { status.percent / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
            }
            statusMessageOrNull(status)?.let { message -> StatusStrip(status, message) }
            AnimatedVisibility(copyBarForced || copyBarRequested) {
                CopyBar(
                    card = card,
                    requiresPin = provider.requiresPin,
                    clipboard = clipboard,
                    onCopied = { scope.launch { snackbar.showSnackbar(copiedMessage) } },
                    onRefill = if (controller?.bridgeAvailable == true && page.autofill != AutofillState.COPY_BAR_ONLY) {
                        { controller?.refill(card) }
                    } else {
                        null
                    },
                )
            }
            WebViewHost(webViewHolder.webView, Modifier.weight(1f).fillMaxWidth())
        }
    }

    if (manualOpen) {
        ManualResultDialog(
            onDismiss = { manualOpen = false },
            onConfirm = {
                manualOpen = false
                latestOnResult(it.balance, it.status, it.expiry)
            },
        )
    }

    externalUrl?.let { url ->
        val host = checkNotNull(Uri.parse(url).host) { "external navigation without host" }
        AlertDialog(
            onDismissRequest = { externalUrl = null },
            title = { Text(stringResource(R.string.external_title)) },
            text = { Text(stringResource(R.string.external_body, host)) },
            confirmButton = {
                TextButton(onClick = {
                    externalUrl = null
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
                    try {
                        context.startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                        scope.launch { snackbar.showSnackbar(noBrowser) }
                    }
                }) { Text(stringResource(R.string.external_open)) }
            },
            dismissButton = { TextButton(onClick = { externalUrl = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

@Composable
private fun CheckBottomBar(grabEnabled: Boolean, onGrab: () -> Unit, onEnterManually: () -> Unit) {
    Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onGrab, enabled = grabEnabled, modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.check_grab_result),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(onClick = onEnterManually, modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.check_enter_manually),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StatusStrip(status: CheckStatus, message: String) {
    val colors = MaterialTheme.statusColors
    Surface(
        color = colors.container(status.tone),
        contentColor = colors.content(status.tone),
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(status.tone.icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun statusMessageOrNull(status: CheckStatus): String? = when (status) {
    is CheckStatus.LoadError -> stringResource(R.string.check_status_load_error, status.description)
    is CheckStatus.PortalError -> stringResource(R.string.check_status_portal_error, status.text)
    CheckStatus.GrabEmpty -> stringResource(R.string.check_status_grab_empty)
    CheckStatus.MissingFields -> stringResource(R.string.check_status_missing_fields)
    CheckStatus.BridgeUnavailable -> stringResource(R.string.check_status_bridge_unavailable)
    is CheckStatus.Loading, CheckStatus.PageReady, CheckStatus.Filled, CheckStatus.NoSelectors -> null
}

@Composable
private fun WebViewHost(webView: WebView, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            FrameLayout(context).also { container ->
                (webView.parent as? ViewGroup)?.removeView(webView)
                container.addView(webView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                webView.onResume()
            }
        },
        onRelease = { container ->
            webView.onPause()
            container.removeAllViews()
        },
    )
}
