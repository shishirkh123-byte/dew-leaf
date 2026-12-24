package com.example.ui.components

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.Gravity
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.shield.ContentShieldEngine
import com.example.ui.BrowserTab
import com.example.ui.theme.LocalNoorGlassPalette
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private const val MAX_RESIDENT_WEBVIEWS = 6

private const val FOCUS_INPUT_SCROLL_JS = """
(function() {
  var el = document.activeElement;
  if (!el) return;
  var tag = (el.tagName || '').toUpperCase();
  if (tag === 'INPUT' || tag === 'TEXTAREA' || el.isContentEditable) {
    var rect = el.getBoundingClientRect();
    if (rect.bottom > window.innerHeight - 12 || rect.top < 0) {
      el.scrollIntoView({ block: 'center', behavior: 'auto' });
    }
  }
})();
"""

fun sanitizeChromeUserAgent(rawUa: String): String {
    if (rawUa.isBlank()) return rawUa
    return rawUa
        .replace("; wv)", ")")
        .replace("; wv;", ";")
        .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
        .replace("  ", " ")
        .trim()
}

class WebViewHostCallbacks(
    var adBlockEnabled: Boolean = true,
    var aiShieldEnabled: Boolean = true,
    var canRunAiInspection: Boolean = true,
    var onProgress: (String, Int) -> Unit = { _, _ -> },
    var onMetadataUpdate: (String, String, String, Boolean, Boolean) -> Unit = { _, _, _, _, _ -> },
    var onPageFinished: (String, String, String, Boolean, Boolean) -> Unit = { _, _, _, _, _ -> },
    var onInspectDom: (String, String, String, Bitmap?) -> Unit = { _, _, _, _ -> },
    var onDownloadRequested: (String, String?, String?, String?, String?) -> Unit = { _, _, _, _, _ -> },
    var onOpenInNewTab: (String) -> Unit = {},
    var onEnterFullscreenVideo: (View, WebChromeClient.CustomViewCallback) -> Unit = { _, _ -> },
    var onExitFullscreenVideo: () -> Unit = {},
    var onOpenFileChooser: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Unit = { cb, _ ->
        cb.onReceiveValue(null)
    },
    var onGoogleCookiesUpdated: () -> Unit = {},
    var onResourceBlocked: () -> Unit = {},
    var onRendererCrashed: (String) -> Unit = {}
)

class PooledWebViewHolder(
    rawDefaultUserAgent: String
) {
    val defaultUserAgent: String = sanitizeChromeUserAgent(rawDefaultUserAgent)
    val pool = mutableMapOf<String, WebView>()
    val requestedUrlByTab = mutableMapOf<String, String>()
    var activePopupTabId by mutableStateOf<String?>(null)
        private set
    var activePopupWebView by mutableStateOf<WebView?>(null)
        private set
    var activePopupTitle by mutableStateOf("Sign in with Google")
        private set
    private val lruOrder = ArrayDeque<String>()
    private val savedTabStates = mutableMapOf<String, Bundle>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var standbyWebView: WebView? = null

    fun closePopupWindow() {
        val popup = activePopupWebView
        activePopupWebView = null
        activePopupTabId = null
        activePopupTitle = "Sign in with Google"
        if (popup != null) {
            (popup.parent as? ViewGroup)?.removeView(popup)
            popup.stopLoading()
            popup.destroy()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun prewarmStandby(context: Context) {
        if (standbyWebView == null) {
            standbyWebView = createRawWebView(context.applicationContext, isDesktopSite = false)
        }
    }

    private fun scheduleStandbyPrewarm(context: Context) {
        if (standbyWebView != null) return
        val appCtx = context.applicationContext
        mainHandler.postDelayed({
            if (standbyWebView == null && pool.size < MAX_RESIDENT_WEBVIEWS) {
                runCatching { standbyWebView = createRawWebView(appCtx, isDesktopSite = false) }
            }
        }, 180L)
    }

    private fun markActiveTabPriority(activeTabId: String) {
        lruOrder.remove(activeTabId)
        lruOrder.addLast(activeTabId)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            pool.forEach { (id, wv) ->
                runCatching {
                    if (id == activeTabId) {
                        wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                    } else {
                        wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
                    }
                }
            }
        }
    }

    private fun evictOldestIfAtCapacity(neededForTabId: String) {
        while (pool.size >= MAX_RESIDENT_WEBVIEWS && lruOrder.isNotEmpty()) {
            val candidateId = lruOrder.firstOrNull { it != neededForTabId } ?: break
            lruOrder.remove(candidateId)
            pool.remove(candidateId)?.let { evicted ->
                val bundle = Bundle()
                runCatching { evicted.saveState(bundle) }
                if (!bundle.isEmpty) {
                    savedTabStates[candidateId] = bundle
                }
                (evicted.parent as? ViewGroup)?.removeView(evicted)
                evicted.stopLoading()
                evicted.destroy()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun obtainForTab(
        context: Context,
        tab: BrowserTab,
        isDesktopSite: Boolean,
        callbacks: WebViewHostCallbacks
    ): WebView {
        pool[tab.id]?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
            existing.onResume()
            markActiveTabPriority(tab.id)
            if (tab.url.isNotBlank() && existing.url != tab.url && requestedUrlByTab[tab.id] != tab.url) {
                requestedUrlByTab[tab.id] = tab.url
                existing.loadUrl(tab.url)
            }
            return existing
        }

        evictOldestIfAtCapacity(tab.id)

        val consumedStandby = standbyWebView != null
        val webView = standbyWebView?.also { standbyWebView = null }
            ?: createRawWebView(context.applicationContext, isDesktopSite)

        configureTabClients(webView, tab, isDesktopSite, callbacks)
        pool[tab.id] = webView
        webView.onResume()
        markActiveTabPriority(tab.id)

        val savedState = savedTabStates.remove(tab.id)
        if (savedState != null) {
            val restored = webView.restoreState(savedState)
            if (restored != null) {
                requestedUrlByTab[tab.id] = tab.url
            } else if (tab.url.isNotBlank()) {
                requestedUrlByTab[tab.id] = tab.url
                webView.loadUrl(tab.url)
            }
        } else if (tab.url.isNotBlank()) {
            requestedUrlByTab[tab.id] = tab.url
            webView.loadUrl(tab.url)
        }

        if (consumedStandby) {
            scheduleStandbyPrewarm(context)
        }
        return webView
    }

    fun disposeTab(tabId: String) {
        if (activePopupTabId == tabId) {
            closePopupWindow()
        }
        requestedUrlByTab.remove(tabId)
        savedTabStates.remove(tabId)
        lruOrder.remove(tabId)
        pool.remove(tabId)?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        }
    }

    fun disposeAll() {
        closePopupWindow()
        mainHandler.removeCallbacksAndMessages(null)
        requestedUrlByTab.clear()
        savedTabStates.clear()
        lruOrder.clear()
        pool.values.forEach { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        }
        pool.clear()
        standbyWebView?.let { wv ->
            wv.stopLoading()
            wv.destroy()
        }
        standbyWebView = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createRawWebView(context: Context, isDesktopSite: Boolean): WebView {
        return object : WebView(context) {
            override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
                super.onSizeChanged(w, h, ow, oh)
                // When the soft keyboard shrinks the WebView, ensure focused inputs stay visible above the keyboard.
                if (oh > 0 && h > 0 && oh - h > 120 && hasFocus()) {
                    post {
                        evaluateJavascript(FOCUS_INPUT_SCROLL_JS, null)
                    }
                }
            }
        }.apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setLayerType(View.LAYER_TYPE_NONE, null)
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            isScrollbarFadingEnabled = true
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
            overScrollMode = WebView.OVER_SCROLL_IF_CONTENT_SCROLLS

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            }

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadsImagesAutomatically = true
                useWideViewPort = true
                loadWithOverviewMode = isDesktopSite
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = true
                mediaPlaybackRequiresUserGesture = false
                allowContentAccess = true
                allowFileAccess = false
                offscreenPreRaster = false
                textZoom = 100
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                cacheMode = WebSettings.LOAD_DEFAULT
                userAgentString = if (isDesktopSite) DESKTOP_USER_AGENT else defaultUserAgent
            }
        }
    }

    private fun configureTabClients(
        webView: WebView,
        tab: BrowserTab,
        isDesktopSite: Boolean,
        callbacks: WebViewHostCallbacks
    ) {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            loadWithOverviewMode = isDesktopSite
            userAgentString = if (isDesktopSite) DESKTOP_USER_AGENT else defaultUserAgent
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            if (!url.isNullOrBlank() && !ContentShieldEngine.isStrictlyAdultUrl(url)) {
                val referer = webView.url ?: tab.url
                callbacks.onDownloadRequested(url, contentDisposition, mimetype, userAgent, referer)
            }
        }

        val defaultPoster: Bitmap by lazy {
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
                eraseColor(AndroidColor.BLACK)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                callbacks.onProgress(tab.id, newProgress)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val u = view?.url.orEmpty()
                if (u.isNotBlank()) {
                    callbacks.onMetadataUpdate(
                        tab.id,
                        u,
                        title.orEmpty(),
                        view?.canGoBack() == true,
                        view?.canGoForward() == true
                    )
                }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null || callback == null) {
                    callback?.onCustomViewHidden()
                    return
                }
                (view.parent as? ViewGroup)?.removeView(view)
                callbacks.onEnterFullscreenVideo(view, callback)
            }

            override fun onHideCustomView() {
                callbacks.onExitFullscreenVideo()
            }

            override fun getDefaultVideoPoster(): Bitmap = defaultPoster

            override fun getVideoLoadingProgressView(): View {
                return FrameLayout(webView.context).apply {
                    setBackgroundColor(AndroidColor.BLACK)
                    addView(
                        ProgressBar(webView.context).apply {
                            isIndeterminate = true
                        },
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                    )
                }
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                val protectedMedia = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                if (request.resources?.contains(protectedMedia) == true) {
                    request.grant(arrayOf(protectedMedia))
                } else {
                    request.deny()
                }
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (filePathCallback == null) return false
                callbacks.onOpenFileChooser(filePathCallback, fileChooserParams)
                return true
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val hitTest = view?.hitTestResult
                val targetUrl = hitTest?.extra
                if (!isDialog && !targetUrl.isNullOrBlank() && isUserGesture) {
                    if (!ContentShieldEngine.isStrictlyAdultUrl(targetUrl)) {
                        callbacks.onOpenInNewTab(targetUrl)
                    }
                    return false
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                closePopupWindow()
                val popupWebView = createRawWebView(webView.context.applicationContext, isDesktopSite).apply {
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.userAgentString = if (isDesktopSite) DESKTOP_USER_AGENT else defaultUserAgent

                    webChromeClient = object : WebChromeClient() {
                        override fun onReceivedTitle(v: WebView?, title: String?) {
                            if (!title.isNullOrBlank()) {
                                activePopupTitle = title
                            }
                        }

                        override fun onCloseWindow(window: WebView?) {
                            CookieManager.getInstance().flush()
                            callbacks.onGoogleCookiesUpdated()
                            closePopupWindow()
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            v: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val popupTarget = request?.url?.toString().orEmpty()
                            if (popupTarget.isBlank()) return false
                            if (popupTarget.startsWith("http://") || popupTarget.startsWith("https://")) {
                                return ContentShieldEngine.isStrictlyAdultUrl(popupTarget)
                            }
                            return try {
                                val intent = if (popupTarget.startsWith("intent://")) {
                                    Intent.parseUri(popupTarget, Intent.URI_INTENT_SCHEME)
                                } else {
                                    Intent(Intent.ACTION_VIEW, Uri.parse(popupTarget))
                                }
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                webView.context.startActivity(intent)
                                true
                            } catch (_: Exception) {
                                true
                            }
                        }

                        override fun onPageFinished(v: WebView?, url: String?) {
                            super.onPageFinished(v, url)
                            CookieManager.getInstance().flush()
                            val host = Uri.parse(url.orEmpty()).host.orEmpty()
                            if (host.isNotBlank()) {
                                activePopupTitle = host
                            }
                            if (url.orEmpty().contains("google.com", ignoreCase = true)) {
                                callbacks.onGoogleCookiesUpdated()
                            }
                        }
                    }
                }
                activePopupTabId = tab.id
                activePopupWebView = popupWebView
                activePopupTitle = "Sign in"
                transport.webView = popupWebView
                resultMsg.sendToTarget()
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                closePopupWindow()
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUri = request?.url ?: return null
                if (ContentShieldEngine.shouldBlockResource(reqUri, callbacks.adBlockEnabled)) {
                    callbacks.onResourceBlocked()
                    return ContentShieldEngine.emptyBlockedResponse()
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val targetUrl = request?.url?.toString().orEmpty()
                if (targetUrl.isBlank()) return false

                if (targetUrl.startsWith("http://") || targetUrl.startsWith("https://")) {
                    if (ContentShieldEngine.isStrictlyAdultUrl(targetUrl)) {
                        return true
                    }
                    return false
                }

                return try {
                    val intent = if (targetUrl.startsWith("intent://")) {
                        Intent.parseUri(targetUrl, Intent.URI_INTENT_SCHEME)
                    } else {
                        Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                    }
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    webView.context.startActivity(intent)
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                requestedUrlByTab.remove(tab.id)
                lruOrder.remove(tab.id)
                pool.remove(tab.id)?.let { dead ->
                    (dead.parent as? ViewGroup)?.removeView(dead)
                    runCatching { dead.destroy() }
                }
                callbacks.onRendererCrashed(tab.id)
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                val safeUrl = url.orEmpty()
                if (safeUrl.isNotBlank() && safeUrl != "about:blank") {
                    requestedUrlByTab[tab.id] = safeUrl
                    callbacks.onMetadataUpdate(
                        tab.id,
                        safeUrl,
                        view?.title.orEmpty(),
                        view?.canGoBack() == true,
                        view?.canGoForward() == true
                    )
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                val safeUrl = url.orEmpty()
                if (safeUrl.isNotBlank() && safeUrl != "about:blank") {
                    requestedUrlByTab[tab.id] = safeUrl
                    callbacks.onMetadataUpdate(
                        tab.id,
                        safeUrl,
                        view?.title.orEmpty(),
                        view?.canGoBack() == true,
                        view?.canGoForward() == true
                    )
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val safeUrl = url.orEmpty()
                if (safeUrl.isBlank() || safeUrl == "about:blank") return

                requestedUrlByTab[tab.id] = safeUrl
                CookieManager.getInstance().flush()
                if (safeUrl.contains("google.com", ignoreCase = true)) {
                    callbacks.onGoogleCookiesUpdated()
                }

                if (callbacks.adBlockEnabled) {
                    view?.evaluateJavascript(ContentShieldEngine.AD_COLLAPSE_CSS_JS, null)
                }

                callbacks.onPageFinished(
                    tab.id,
                    safeUrl,
                    view?.title.orEmpty(),
                    view?.canGoBack() == true,
                    view?.canGoForward() == true
                )
            }
        }
    }
}

@Composable
fun BrowserWebViewStage(
    activeTab: BrowserTab,
    loadingProgressFlow: StateFlow<Int>,
    poolHolder: PooledWebViewHolder,
    callbacks: WebViewHostCallbacks,
    isDesktopSite: Boolean,
    onReturnHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNoorGlassPalette.current
    val lastDesktopApplied = remember(activeTab.id) { mutableStateOf(isDesktopSite) }
    val latestCallbacks by rememberUpdatedState(callbacks)

    Box(modifier = modifier.fillMaxSize()) {
        if (activeTab.isBlockedPage) {
            BlockedContentScreen(
                reason = activeTab.blockedReason,
                onReturnHome = onReturnHome,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            )
        } else {
            androidx.compose.runtime.key(activeTab.id) {
                AndroidView(
                    factory = { ctx ->
                        poolHolder.obtainForTab(
                            context = ctx,
                            tab = activeTab,
                            isDesktopSite = isDesktopSite,
                            callbacks = latestCallbacks
                        )
                    },
                    update = { wv ->
                        if (lastDesktopApplied.value != isDesktopSite) {
                            lastDesktopApplied.value = isDesktopSite
                            wv.settings.userAgentString = if (isDesktopSite) DESKTOP_USER_AGENT else poolHolder.defaultUserAgent
                            wv.settings.loadWithOverviewMode = isDesktopSite
                        }
                    },
                    onRelease = { wv ->
                        // Detach cleanly without destroying Chromium state so switching back is instant
                        (wv.parent as? ViewGroup)?.removeView(wv)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            TabLoadingProgressBar(
                loadingProgressFlow = loadingProgressFlow,
                color = palette.accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .align(Alignment.TopCenter)
            )

            val popupWv = poolHolder.activePopupWebView
            if (popupWv != null && poolHolder.activePopupTabId == activeTab.id) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xA6030712))
                        .padding(horizontal = 10.dp, vertical = 12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(22.dp))
                            .background(palette.glassSheet)
                            .border(1.dp, palette.glassBorder, RoundedCornerShape(22.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = palette.emerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = poolHolder.activePopupTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { poolHolder.closePopupWindow() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(palette.textPrimary.copy(alpha = 0.08f))
                                    .testTag("close_oauth_popup_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close sign-in window",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        androidx.compose.runtime.key(popupWv) {
                            AndroidView(
                                factory = {
                                    (popupWv.parent as? ViewGroup)?.removeView(popupWv)
                                    popupWv
                                },
                                onRelease = { view ->
                                    (view.parent as? ViewGroup)?.removeView(view)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun unescapeEvaluateJsJson(raw: String?): String {
    if (raw.isNullOrBlank() || raw == "null") return "{}"
    return try {
        JSONObject("{\"v\":$raw}").getString("v")
    } catch (_: Exception) {
        raw.trim('"')
    }
}

private fun captureViewportAsync(
    webView: WebView,
    onCaptured: (Bitmap?) -> Unit
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || webView.width <= 0 || webView.height <= 0) {
        onCaptured(null)
        return
    }
    val activity = webView.context as? Activity
    val window = activity?.window
    if (window == null || !webView.isAttachedToWindow) {
        onCaptured(null)
        return
    }

    try {
        val location = IntArray(2)
        webView.getLocationInWindow(location)
        val rect = Rect(
            location[0],
            location[1],
            location[0] + webView.width,
            location[1] + webView.height
        )
        if (rect.width() <= 0 || rect.height() <= 0) {
            onCaptured(null)
            return
        }
        val targetW = 320
        val targetH = ((webView.height.toFloat() / webView.width.toFloat()) * targetW)
            .toInt()
            .coerceIn(220, 640)
        val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.RGB_565)
        PixelCopy.request(
            window,
            rect,
            bitmap,
            { copyResult ->
                if (copyResult == PixelCopy.SUCCESS) {
                    onCaptured(bitmap)
                } else {
                    bitmap.recycle()
                    onCaptured(null)
                }
            },
            Handler(Looper.getMainLooper())
        )
    } catch (_: Exception) {
        onCaptured(null)
    }
}

@Composable
private fun BlockedContentScreen(
    reason: String,
    onReturnHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNoorGlassPalette.current
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        LiquidGlassCard(
            strong = true,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(palette.emerald.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = "Clean Browsing Protection",
                        tint = palette.emerald,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.ai_shield_blocked_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = reason.ifBlank { stringResource(R.string.ai_shield_blocked_subtitle) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onReturnHome,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = Color(0xFF050811)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("blocked_return_home_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Home,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.go_home_button),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TabLoadingProgressBar(
    loadingProgressFlow: StateFlow<Int>,
    color: Color,
    modifier: Modifier = Modifier
) {
    val progress by loadingProgressFlow.collectAsStateWithLifecycle()
    if (progress in 1..99) {
        LinearProgressIndicator(
            progress = { (progress / 100f).coerceIn(0.05f, 1f) },
            color = color,
            trackColor = Color.Transparent,
            modifier = modifier
        )
    }
}
