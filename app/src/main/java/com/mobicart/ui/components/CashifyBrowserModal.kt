package com.mobicart.ui.components

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mobicart.ui.theme.MobiColors
import com.mobicart.util.CashifySyncEngine

private class CashifyJsBridge(
    private val onQuoteDetected: (amount: String, pageUrl: String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onPriceDetected(amountDigits: String, pageUrl: String) {
        val clean = amountDigits.filter { it.isDigit() }
        if (clean.length in 4..6) {
            mainHandler.post {
                onQuoteDetected(clean, pageUrl)
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CashifyBrowserModal(
    initialUrl: String = CashifySyncEngine.CASHIFY_BASE_URL,
    deviceLabel: String = "",
    onQuoteCaptured: (amount: Double, referenceUrl: String) -> Unit,
    onDismiss: () -> Unit
) {
    val safeInitialUrl = if (CashifySyncEngine.isAllowedCashifyUrl(initialUrl)) {
        initialUrl
    } else {
        CashifySyncEngine.CASHIFY_BASE_URL
    }

    var currentUrl by remember { mutableStateOf(safeInitialUrl) }
    var capturedPriceText by remember { mutableStateOf("") }
    var detectedHint by remember { mutableStateOf<String?>(null) }
    var blockedNotice by remember { mutableStateOf<String?>(null) }
    var isPageLoading by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { CookieManager.getInstance().flush() }
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    val observerJs = remember {
        """
        (function() {
            if (window.__mobicartCashifyObserver) return;
            function scanPrices() {
                try {
                    var text = document.body ? document.body.innerText : '';
                    var matches = text.match(/₹\s*([0-9,]{4,8})/g);
                    if (matches && matches.length > 0) {
                        var digits = matches[matches.length - 1].replace(/[^0-9]/g, '');
                        if (digits.length >= 4 && window.MobiCartCashifyBridge) {
                            window.MobiCartCashifyBridge.onPriceDetected(digits, window.location.href);
                        }
                    }
                } catch (e) {}
            }
            window.__mobicartCashifyObserver = new MutationObserver(function() { scanPrices(); });
            if (document.body) {
                window.__mobicartCashifyObserver.observe(document.body, { childList: true, subtree: true, characterData: true });
                scanPrices();
            }
        })();
        """.trimIndent()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Navigation & URL Toolbar
                Surface(tonalElevation = 3.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val wv = webViewRef
                                    if (wv != null && wv.canGoBack()) wv.goBack() else onDismiss()
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (deviceLabel.isNotBlank()) "Cashify Quote • $deviceLabel" else "Cashify Live Quote Browser",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    currentUrl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MobiColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { webViewRef?.reload() }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Reload")
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Default.Close, contentDescription = "Close")
                            }
                        }
                        if (isPageLoading) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        if (blockedNotice != null) {
                            Text(
                                blockedNotice!!,
                                color = MobiColors.RoseDanger,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }

                // Sandboxed WebView restricted to *.cashify.in
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                val cookieMgr = CookieManager.getInstance()
                                cookieMgr.setAcceptCookie(true)
                                cookieMgr.setAcceptThirdPartyCookies(this, true)

                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.loadsImagesAutomatically = true
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true

                                addJavascriptInterface(
                                    CashifyJsBridge { detectedDigits, pageUrl ->
                                        detectedHint = "Auto-detected ₹$detectedDigits on page"
                                        if (capturedPriceText.isBlank()) {
                                            capturedPriceText = detectedDigits
                                        }
                                        if (CashifySyncEngine.isAllowedCashifyUrl(pageUrl)) {
                                            currentUrl = pageUrl
                                        }
                                    },
                                    "MobiCartCashifyBridge"
                                )

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val targetUrl = request?.url?.toString().orEmpty()
                                        if (!CashifySyncEngine.isAllowedCashifyUrl(targetUrl)) {
                                            blockedNotice = "Blocked non-Cashify domain: $targetUrl"
                                            return true
                                        }
                                        blockedNotice = null
                                        currentUrl = targetUrl
                                        return false
                                    }

                                    override fun onPageStarted(
                                        view: WebView?,
                                        url: String?,
                                        favicon: android.graphics.Bitmap?
                                    ) {
                                        isPageLoading = true
                                        if (url != null && CashifySyncEngine.isAllowedCashifyUrl(url)) {
                                            currentUrl = url
                                        }
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isPageLoading = false
                                        runCatching { CookieManager.getInstance().flush() }
                                        view?.evaluateJavascript(observerJs, null)
                                    }
                                }

                                webViewRef = this
                                loadUrl(safeInitialUrl)
                            }
                        }
                    )
                }

                // Bottom Capture Quote Bar
                Surface(tonalElevation = 6.dp, shadowElevation = 8.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (detectedHint != null) {
                            Text(
                                detectedHint!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = MobiColors.TealAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = capturedPriceText,
                                onValueChange = { capturedPriceText = it.filter { c -> c.isDigit() } },
                                label = { Text("Cashify Quote (₹)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            val parsed = capturedPriceText.toDoubleOrNull() ?: 0.0
                            Button(
                                enabled = parsed > 0.0,
                                onClick = {
                                    onQuoteCaptured(parsed, currentUrl)
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(52.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Capture Quote", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
