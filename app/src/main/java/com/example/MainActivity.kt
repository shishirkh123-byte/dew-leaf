package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import coil.compose.AsyncImage
import com.example.security.GoogleAccountState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.download.DownloadStatus
import com.example.network.ProxyStatus
import com.example.security.configureAppCheck
import com.example.ui.BrowserViewModel
import com.example.ui.WebViewCommand
import com.example.ui.components.AnimatedNatureScene
import com.example.ui.components.BrowserFloatingDock
import com.example.ui.components.BrowserMenuSheet
import com.example.ui.components.BrowserWebViewStage
import com.example.ui.components.DownloadsBottomSheet
import com.example.ui.components.FloatingDockRestoreButton
import com.example.ui.components.HistoryLayerScreen
import com.example.ui.components.HomeOverlayScreen
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.NamazReminderBanner
import com.example.ui.components.PooledWebViewHolder
import com.example.ui.components.SpringGlassBox
import com.example.ui.components.TabsBottomSheet
import com.example.ui.components.WebViewHostCallbacks
import com.example.ui.theme.LocalNoorGlassPalette
import com.example.ui.theme.NoorBrowserTheme
import com.example.update.AppUpdateManager
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var incomingUrlState by mutableStateOf<String?>(null)
    private var updateDownloadTriggerCount by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or ViewModel creation.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        enablePeakDisplayRefreshRate()
        incomingUrlState = extractIncomingUrl(intent)
        if (intent?.getBooleanExtra(AppUpdateManager.EXTRA_TRIGGER_UPDATE_DOWNLOAD, false) == true) {
            updateDownloadTriggerCount++
        }

        setContent {
            NoorBrowserApp(
                initialViewUrl = incomingUrlState,
                updateDownloadTriggerCount = updateDownloadTriggerCount
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
        extractIncomingUrl(intent)?.let { url ->
            incomingUrlState = url
        }
        if (intent.getBooleanExtra(AppUpdateManager.EXTRA_TRIGGER_UPDATE_DOWNLOAD, false)) {
            updateDownloadTriggerCount++
        }
    }

    private fun enablePeakDisplayRefreshRate() {
        runCatching {
            val displayManager = getSystemService(DisplayManager::class.java)
            val display: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                this.display ?: displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
            } else {
                displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
            }
            val bestMode = display?.supportedModes?.maxByOrNull { it.refreshRate }
            if (bestMode != null) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = bestMode.modeId
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        preferredRefreshRate = bestMode.refreshRate
                    }
                }
            }
        }
    }

    private fun extractIncomingUrl(intent: Intent?): String? {
        if (intent?.action == Intent.ACTION_VIEW) {
            return intent.dataString
        }
        return null
    }
}

@Composable
fun NoorBrowserApp(
    initialViewUrl: String? = null,
    updateDownloadTriggerCount: Int = 0,
    viewModel: BrowserViewModel = viewModel()
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val urlBarText by viewModel.urlBarText.collectAsStateWithLifecycle()
    val isDesktopSite by viewModel.isDesktopSite.collectAsStateWithLifecycle()
    val showFindBar by viewModel.showFindBar.collectAsStateWithLifecycle()
    val findQuery by viewModel.findQuery.collectAsStateWithLifecycle()
    val quoteIndex by viewModel.quoteIndex.collectAsStateWithLifecycle()
    val namazSchedule by viewModel.namazSchedule.collectAsStateWithLifecycle()
    val showNamazBanner by viewModel.showNamazBanner.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val aiStatusMessage by viewModel.aiStatusMessage.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
    val updateCheckStatus by viewModel.updateCheckStatus.collectAsStateWithLifecycle()
    val shouldPromptNotificationPermission by viewModel.shouldPromptNotificationPermission.collectAsStateWithLifecycle()
    val googleAccount by viewModel.googleAccount.collectAsStateWithLifecycle()
    val proxyState by viewModel.proxyState.collectAsStateWithLifecycle()
    val blockedAdsCount by viewModel.blockedAdsCount.collectAsStateWithLifecycle()

    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    val isHome = activeTab.url.isBlank() && !activeTab.isBlockedPage
    val hasActiveDownloads = downloads.any {
        it.status == DownloadStatus.DOWNLOADING ||
            it.status == DownloadStatus.PROBING ||
            it.status == DownloadStatus.MERGING
    }

    var showDownloadsSheet by rememberSaveable { mutableStateOf(false) }
    var showTabsSheet by rememberSaveable { mutableStateOf(false) }
    var showMenuSheet by rememberSaveable { mutableStateOf(false) }
    var showHistoryLayer by rememberSaveable { mutableStateOf(false) }
    var isDockExpanded by rememberSaveable { mutableStateOf(false) }
    var pendingNotificationPurpose by rememberSaveable { mutableStateOf("namaz") }
    var fullscreenVideoView by remember { mutableStateOf<View?>(null) }
    var fullscreenVideoCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var pendingFileChooserCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileChooserCallback
        pendingFileChooserCallback = null
        if (callback == null) return@rememberLauncherForActivityResult

        val uris: Array<Uri>? = if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val data = result.data!!
            val clipData = data.clipData
            if (clipData != null && clipData.itemCount > 0) {
                Array(clipData.itemCount) { idx -> clipData.getItemAt(idx).uri }
            } else {
                WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
                    ?: data.data?.let { arrayOf(it) }
            }
        } else {
            null
        }
        callback.onReceiveValue(uris)
    }

    val urlFocusRequester = remember { FocusRequester() }

    val defaultUserAgent = remember {
        runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault("")
    }
    val webViewPoolHolder = remember { PooledWebViewHolder(defaultUserAgent) }
    val webViewCallbacks = remember {
        WebViewHostCallbacks(
            onProgress = { tabId, progress -> viewModel.onWebPageProgress(tabId, progress) },
            onMetadataUpdate = { tabId, url, title, back, fwd ->
                viewModel.onWebPageMetadataUpdate(tabId, url, title, back, fwd)
            },
            onPageFinished = { tabId, url, title, back, fwd ->
                viewModel.onWebPageFinished(tabId, url, title, back, fwd)
            },
            onInspectDom = { tabId, url, domJson, bitmap ->
                viewModel.inspectRenderedPage(tabId, url, domJson, bitmap)
            },
            onDownloadRequested = { url, disp, mime, ua, referer ->
                viewModel.startFastDownload(url, disp, mime, ua, referer)
                showDownloadsSheet = true
            },
            onOpenInNewTab = { url -> viewModel.navigateTo(url, inNewTab = true) },
            onEnterFullscreenVideo = { view, callback ->
                fullscreenVideoCallback?.onCustomViewHidden()
                fullscreenVideoView = view
                fullscreenVideoCallback = callback
            },
            onExitFullscreenVideo = {
                fullscreenVideoView = null
                fullscreenVideoCallback = null
            },
            onOpenFileChooser = { filePathCallback, params ->
                pendingFileChooserCallback?.onReceiveValue(null)
                pendingFileChooserCallback = filePathCallback
                try {
                    val intent = params?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                    fileChooserLauncher.launch(intent)
                } catch (_: Exception) {
                    pendingFileChooserCallback = null
                    filePathCallback.onReceiveValue(null)
                }
            },
            onGoogleCookiesUpdated = {
                viewModel.refreshGoogleSession()
            },
            onResourceBlocked = {
                viewModel.onResourceBlocked()
            },
            onRendererCrashed = { crashedTabId ->
                viewModel.recoverFromRendererCrash(crashedTabId)
            }
        )
    }
    webViewCallbacks.adBlockEnabled = settings.adBlockEnabled
    webViewCallbacks.aiShieldEnabled = false
    webViewCallbacks.canRunAiInspection = false

    DisposableEffect(Unit) {
        onDispose {
            pendingFileChooserCallback?.onReceiveValue(null)
            pendingFileChooserCallback = null
            fullscreenVideoCallback?.onCustomViewHidden()
            fullscreenVideoView = null
            fullscreenVideoCallback = null
            webViewPoolHolder.disposeAll()
        }
    }

    // Pre-warm Chromium & standby WebView right after first frame so first link tap opens with zero cold-start lag
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { webViewPoolHolder.prewarmStandby(context) }
    }

    // Collect WebView commands continuously so commands are never missed across Home <-> Tab transitions
    LaunchedEffect(Unit) {
        viewModel.webViewCommands.collect { cmd ->
            when (cmd) {
                is WebViewCommand.LoadUrl -> {
                    val existingWv = webViewPoolHolder.pool[cmd.tabId]
                    if (existingWv != null && webViewPoolHolder.requestedUrlByTab[cmd.tabId] != cmd.url) {
                        webViewPoolHolder.requestedUrlByTab[cmd.tabId] = cmd.url
                        existingWv.loadUrl(cmd.url)
                    }
                }
                is WebViewCommand.GoBack -> webViewPoolHolder.pool[cmd.tabId]?.goBack()
                is WebViewCommand.GoForward -> webViewPoolHolder.pool[cmd.tabId]?.goForward()
                is WebViewCommand.Reload -> webViewPoolHolder.pool[cmd.tabId]?.reload()
                is WebViewCommand.InjectJs -> webViewPoolHolder.pool[cmd.tabId]?.evaluateJavascript(cmd.script, null)
                is WebViewCommand.FindAll -> {
                    if (cmd.query.isBlank()) {
                        webViewPoolHolder.pool[cmd.tabId]?.clearMatches()
                    } else {
                        webViewPoolHolder.pool[cmd.tabId]?.findAllAsync(cmd.query)
                    }
                }
                is WebViewCommand.FindNext -> webViewPoolHolder.pool[cmd.tabId]?.findNext(cmd.forward)
                is WebViewCommand.DisposeTab -> webViewPoolHolder.disposeTab(cmd.tabId)
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        when (pendingNotificationPurpose) {
            "update" -> {
                if (granted) {
                    viewModel.onUpdateNotificationPermissionGranted()
                } else {
                    viewModel.showToast("Notification permission denied; enable in Android Settings for update alerts")
                }
            }
            "startup" -> {
                if (granted) {
                    viewModel.onUpdateNotificationPermissionGranted()
                }
            }
            else -> {
                if (granted) {
                    viewModel.triggerNamazAlertTest()
                } else {
                    viewModel.showToast("Notification permission denied; showing in-app alert")
                    viewModel.triggerNamazAlertTest()
                }
            }
        }
    }

    LaunchedEffect(shouldPromptNotificationPermission) {
        if (shouldPromptNotificationPermission) {
            viewModel.markNotificationPermissionPrompted()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingNotificationPurpose = "startup"
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(availableUpdate) {
        if (availableUpdate != null) {
            showMenuSheet = false
        }
    }

    LaunchedEffect(initialViewUrl) {
        if (!initialViewUrl.isNullOrBlank()) {
            viewModel.navigateTo(initialViewUrl)
        }
    }

    LaunchedEffect(updateDownloadTriggerCount) {
        if (updateDownloadTriggerCount > 0) {
            viewModel.triggerUpdateDownloadFromIntent { showDownloadsSheet = true }
        }
    }

    // Auto-hide the bottom bar when entering a website if enabled
    LaunchedEffect(isHome, settings.autoHideBottomBar, activeTab.id) {
        if (!isHome && settings.autoHideBottomBar) {
            isDockExpanded = false
        }
    }

    val performSmartBack = remember(viewModel, webViewPoolHolder) {
        {
            val currentTab = viewModel.getActiveTab()
            val wv = webViewPoolHolder.pool[currentTab.id]
            if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else if (currentTab.canGoBack) {
                viewModel.navigateBack()
            } else {
                webViewPoolHolder.requestedUrlByTab.remove(currentTab.id)
                viewModel.goHome()
            }
        }
    }

    val hasPopupOpen = webViewPoolHolder.activePopupWebView != null
    BackHandler(enabled = fullscreenVideoView != null || hasPopupOpen || showHistoryLayer || !isHome || showDownloadsSheet || showTabsSheet || showMenuSheet || showFindBar) {
        when {
            fullscreenVideoView != null -> {
                val cb = fullscreenVideoCallback
                fullscreenVideoView = null
                fullscreenVideoCallback = null
                cb?.onCustomViewHidden()
            }
            hasPopupOpen -> webViewPoolHolder.closePopupWindow()
            showHistoryLayer -> showHistoryLayer = false
            showDownloadsSheet -> showDownloadsSheet = false
            showTabsSheet -> showTabsSheet = false
            showMenuSheet -> showMenuSheet = false
            showFindBar -> viewModel.toggleFindBar()
            !isHome -> performSmartBack()
        }
    }

    NoorBrowserTheme(
        isNight = settings.isNightScene,
        isIncognito = false
    ) {
        val palette = LocalNoorGlassPalette.current
        val showNatureBackdrop = isHome || activeTab.isBlockedPage
        val isFullscreenVideo = fullscreenVideoView != null
        val anyOverlayOpen = showMenuSheet || showTabsSheet || showDownloadsSheet || showHistoryLayer || availableUpdate != null
        var sceneAnimationAllowed by remember { mutableStateOf(true) }
        LaunchedEffect(anyOverlayOpen) {
            if (anyOverlayOpen) {
                sceneAnimationAllowed = false
            } else {
                delay(190)
                sceneAnimationAllowed = true
            }
        }
        val view = LocalView.current
        LaunchedEffect(isFullscreenVideo, showNatureBackdrop, settings.isNightScene) {
            val activity = view.context as? Activity
            val window = activity?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                if (isFullscreenVideo) {
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                    if (activity.requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    }
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                    controller.isAppearanceLightStatusBars = !showNatureBackdrop && !settings.isNightScene
                    if (activity.requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }
            }
        }

        val onGoHome = remember(viewModel, webViewPoolHolder, activeTab.id) {
            {
                webViewPoolHolder.requestedUrlByTab.remove(activeTab.id)
                viewModel.goHome()
            }
        }
        val onToggleDayNight = remember(viewModel) { { viewModel.toggleDayNightScene() } }
        val onCycleQuote = remember(viewModel) { { viewModel.cycleQuote() } }
        val onFocusUrlBar = remember(urlFocusRequester) { { urlFocusRequester.requestFocus() } }
        val onNavigateUrl = remember(viewModel) {
            { url: String ->
                if (settings.autoHideBottomBar) isDockExpanded = false
                viewModel.navigateTo(url)
            }
        }
        val onOpenDownloads = remember { { showDownloadsSheet = true } }
        val onOpenTabs = remember { { showTabsSheet = true } }
        val onOpenMenu = remember { { showMenuSheet = true } }
        val onDismissMenu = remember { { showMenuSheet = false } }
        val onDismissTabs = remember { { showTabsSheet = false } }
        val onDismissDownloads = remember { { showDownloadsSheet = false } }
        val onDismissHistory = remember { { showHistoryLayer = false } }
        val onOpenHistory = remember { { showHistoryLayer = true } }
        val onUrlChange = remember(viewModel) { { text: String -> viewModel.onUrlBarTextChanged(text) } }
        val onSubmitUrl = remember(viewModel, settings.autoHideBottomBar) {
            {
                if (settings.autoHideBottomBar) isDockExpanded = false
                viewModel.submitUrlOrSearch(viewModel.urlBarText.value)
            }
        }
        val onReload = remember(viewModel) { { viewModel.reloadCurrentTab() } }
        val onBack = performSmartBack
        val onForward = remember(viewModel, webViewPoolHolder, activeTab.id) {
            {
                val wv = webViewPoolHolder.pool[activeTab.id]
                if (wv != null && wv.canGoForward()) {
                    wv.goForward()
                } else {
                    viewModel.navigateForward()
                }
            }
        }
        val onBookmarkClick = remember(viewModel) { { viewModel.bookmarkCurrentPage() } }
        val onFindQueryChange = remember(viewModel) { { q: String -> viewModel.updateFindQuery(q) } }
        val onFindNext = remember(viewModel) { { fwd: Boolean -> viewModel.findNext(fwd) } }
        val onCloseFindBar = remember(viewModel) { { viewModel.toggleFindBar() } }
        val onDismissNamazBanner = remember(viewModel) { { viewModel.dismissNamazBanner() } }
        val onTestNamazAlert = remember(viewModel, context, notificationPermissionLauncher) {
            {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    pendingNotificationPurpose = "namaz"
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.triggerNamazAlertTest()
                }
            }
        }
        val onCheckForUpdates = remember(viewModel, context, notificationPermissionLauncher) {
            {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    pendingNotificationPurpose = "update"
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                viewModel.resetUpdateFeedToDefault()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (showNatureBackdrop) palette.baseBackground
                    else if (settings.isNightScene) Color(0xFF0A0F1B)
                    else Color(0xFFFFFFFF)
                )
        ) {
            // 1. Live GPU Nature Scene (pauses automatically while sheets/layers or webpages are active for 144Hz smoothness)
            if (showNatureBackdrop) {
                AnimatedNatureScene(
                    isNight = settings.isNightScene,
                    animate = sceneAnimationAllowed,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // 2. Main vertical shell: Top Bar (Home only) + Full-screen Home/Web Stage + Bottom Dock
            // imePadding ensures WebView shrinks above the soft keyboard even when the bottom dock is auto-hidden.
            val isImeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
            ) {
                if (showNatureBackdrop) {
                    Box(modifier = Modifier.statusBarsPadding()) {
                        if (isHome) {
                            val hostActivity = context as? Activity
                            TopBrowserHeader(
                                isNight = settings.isNightScene,
                                googleAccount = googleAccount,
                                onHomeClick = onGoHome,
                                onGoogleSignIn = { viewModel.signInWithGoogle(hostActivity) },
                                onOpenAccountMenu = onOpenMenu,
                                onToggleDayNight = onToggleDayNight
                            )
                        }
                    }
                } else {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsTopHeight(WindowInsets.statusBars)
                            .background(if (settings.isNightScene) Color(0xFF0A0F1B) else Color(0xFFFFFFFF))
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    if (isHome) {
                        HomeOverlayScreen(
                            namazSchedule = namazSchedule,
                            quote = viewModel.getCurrentQuote(quoteIndex),
                            quoteRotationCount = quoteIndex,
                            onTestNamazAlert = onTestNamazAlert,
                            onCycleQuote = onCycleQuote,
                            onFocusUrlBar = onFocusUrlBar,
                            onNavigateUrl = onNavigateUrl
                        )
                    } else {
                        BrowserWebViewStage(
                            activeTab = activeTab,
                            loadingProgressFlow = viewModel.activeLoadingProgress,
                            poolHolder = webViewPoolHolder,
                            callbacks = webViewCallbacks,
                            isDesktopSite = isDesktopSite,
                            onReturnHome = onGoHome
                        )
                    }
                }

                val showDock = isHome || !settings.autoHideBottomBar || isDockExpanded || showFindBar
                if (showDock) {
                    val liveWv = webViewPoolHolder.pool[activeTab.id]
                    BrowserFloatingDock(
                        urlText = urlBarText,
                        canGoBack = (liveWv?.canGoBack() == true) || activeTab.canGoBack,
                        canGoForward = (liveWv?.canGoForward() == true) || activeTab.canGoForward,
                        isHome = isHome,
                        tabCount = tabs.size,
                        hasActiveDownloads = hasActiveDownloads,
                        showFindBar = showFindBar,
                        findQuery = findQuery,
                        showCollapseButton = !isHome && settings.autoHideBottomBar && !showFindBar,
                        urlFocusRequester = urlFocusRequester,
                        onUrlChange = onUrlChange,
                        onSubmitUrl = onSubmitUrl,
                        onReload = onReload,
                        onBack = onBack,
                        onForward = onForward,
                        onHome = onGoHome,
                        onOpenDownloads = onOpenDownloads,
                        onOpenTabs = onOpenTabs,
                        onOpenMenu = onOpenMenu,
                        onBookmarkClick = onBookmarkClick,
                        onCollapseDock = { isDockExpanded = false },
                        onFindQueryChange = onFindQueryChange,
                        onFindNext = onFindNext,
                        onCloseFindBar = onCloseFindBar
                    )
                }
            }

            // 2b. Single Tiny Restore Button when bottom bar auto-hides on websites (hidden while typing so it never covers Send buttons)
            val showRestorePill = !isHome && settings.autoHideBottomBar && !isDockExpanded && !showFindBar && fullscreenVideoView == null && !isImeOpen
            AnimatedVisibility(
                visible = showRestorePill,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.BottomEnd)
            ) {
                FloatingDockRestoreButton(
                    tabCount = tabs.size,
                    hasActiveDownloads = hasActiveDownloads,
                    isProxyActive = proxyState.status == ProxyStatus.CONNECTED,
                    onClick = { isDockExpanded = true }
                )
            }

            // 3. Top Namaz Waqt Notification Banner
            NamazReminderBanner(
                visible = showNamazBanner,
                waqtName = namazSchedule.nextWaqt.name,
                displayTime = namazSchedule.nextWaqt.displayTime,
                cityName = namazSchedule.city.name,
                onDismiss = onDismissNamazBanner,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 6.dp)
            )

            // 4. Subtle Auto-Dismissing Floating Toast / AI Status Notice
            val overlayToast = toastMessage ?: if (!isHome) aiStatusMessage?.let { "AI Shield notice: $it" } else null
            AnimatedVisibility(
                visible = overlayToast != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .imePadding()
                    .padding(bottom = if (isImeOpen) 16.dp else 136.dp)
            ) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 24.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.glassSheet)
                        .border(1.dp, palette.glassBorder, RoundedCornerShape(24.dp))
                ) {
                    Text(
                        text = overlayToast.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textPrimary,
                        maxLines = 3,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }

            // 5. In-Window 120Hz Glass Bottom Sheets
            DownloadsBottomSheet(
                visible = showDownloadsSheet,
                downloads = downloads,
                onStartDirectDownload = { url -> viewModel.startFastDownload(url) },
                onPause = { viewModel.pauseDownload(it) },
                onResume = { viewModel.resumeDownload(it) },
                onRemove = { viewModel.removeDownload(it) },
                onOpenFile = { viewModel.openDownloadedFile(it) },
                onDismiss = onDismissDownloads
            )

            TabsBottomSheet(
                visible = showTabsSheet,
                tabs = tabs,
                activeTabId = activeTabId,
                onSelectTab = {
                    viewModel.switchToTab(it)
                    showTabsSheet = false
                },
                onCloseTab = { viewModel.closeTab(it) },
                onCloseAllTabs = {
                    viewModel.closeAllTabs()
                    showTabsSheet = false
                },
                onNewTab = {
                    viewModel.createNewTab()
                    showTabsSheet = false
                },
                onDismiss = onDismissTabs
            )

            BrowserMenuSheet(
                visible = showMenuSheet,
                settings = settings,
                isDesktopSite = isDesktopSite,
                blockedAdsCount = blockedAdsCount,
                proxyState = proxyState,
                isCheckingUpdate = isCheckingUpdate,
                updateCheckStatus = updateCheckStatus,
                availableUpdate = availableUpdate,
                historyCount = history.size,
                bookmarks = bookmarks,
                googleAccount = googleAccount,
                onGoogleSignIn = { viewModel.signInWithGoogle(context as? Activity) },
                onGoogleSignOut = { viewModel.signOutGoogle() },
                onSelectProxyRegion = { region -> viewModel.selectProxyRegion(region) },
                onToggleProxy = { region -> viewModel.toggleProxyConnection(region) },
                onSwitchProxyRegion = { region -> viewModel.toggleProxyConnection(region, forceReconnect = true) },
                onConnectCustomProxy = { raw -> viewModel.connectCustomProxy(raw) },
                onToggleDesktopSite = { viewModel.toggleDesktopSite() },
                onToggleDayNight = onToggleDayNight,
                onToggleAdBlock = { viewModel.toggleAdBlock() },
                onToggleAutoHideBar = { viewModel.toggleAutoHideBottomBar() },
                onToggleNamazNotifs = { viewModel.toggleNamazNotifications() },
                onOpenFindInPage = {
                    isDockExpanded = true
                    onCloseFindBar()
                },
                onOpenHistoryLayer = onOpenHistory,
                onSelectCity = { viewModel.selectNamazCity(it) },
                onOpenUrl = onNavigateUrl,
                onDeleteBookmark = { id -> viewModel.removeBookmark(id) },
                onCheckForUpdates = onCheckForUpdates,
                onOpenUpdateRelease = { update ->
                    viewModel.downloadUpdateApk(update) { showDownloadsSheet = true }
                },
                onDismiss = onDismissMenu
            )

            // 5a. Dedicated Chrome-Style History Layer
            AnimatedVisibility(
                visible = showHistoryLayer,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                HistoryLayerScreen(
                    history = history,
                    onBack = onDismissHistory,
                    onOpenUrl = onNavigateUrl,
                    onDeleteItem = { id -> viewModel.removeHistoryItem(id) },
                    onClearAll = { viewModel.clearHistory() }
                )
            }

            // 5b. App Update Available Dialog
            availableUpdate?.let { update ->
                AlertDialog(
                    onDismissRequest = {
                        if (!update.forceUpdate) viewModel.dismissAvailableUpdate()
                    },
                    containerColor = palette.glassSheet,
                    titleContentColor = palette.textPrimary,
                    textContentColor = palette.textSecondary,
                    title = {
                        Text(
                            text = "DewLeaf v${update.versionName} Available",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(text = update.changelog)
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                viewModel.downloadUpdateApk(update) { showDownloadsSheet = true }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.emerald,
                                contentColor = Color(0xFF050811)
                            ),
                            modifier = Modifier.testTag("confirm_app_update_button")
                        ) {
                            Text("Update Now", fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = if (!update.forceUpdate) {
                        {
                            TextButton(
                                onClick = { viewModel.dismissAvailableUpdate() },
                                modifier = Modifier.testTag("dismiss_app_update_button")
                            ) {
                                Text("Later", color = palette.textSecondary)
                            }
                        }
                    } else null
                )
            }

            // 6. Fullscreen HTML5 / YouTube Video Overlay
            fullscreenVideoView?.let { customVideoView ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    androidx.compose.runtime.key(customVideoView) {
                        AndroidView(
                            factory = {
                                (customVideoView.parent as? ViewGroup)?.removeView(customVideoView)
                                customVideoView.keepScreenOn = true
                                customVideoView
                            },
                            update = { view ->
                                view.keepScreenOn = true
                                view.layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            },
                            onRelease = { view ->
                                view.keepScreenOn = false
                                (view.parent as? ViewGroup)?.removeView(view)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBrowserHeader(
    isNight: Boolean,
    googleAccount: GoogleAccountState,
    onHomeClick: () -> Unit,
    onGoogleSignIn: () -> Unit,
    onOpenAccountMenu: () -> Unit,
    onToggleDayNight: () -> Unit
) {
    val palette = LocalNoorGlassPalette.current
    val isGoogleActive = googleAccount.isSignedIn || googleAccount.isWebSessionSignedIn
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SpringGlassBox(
            onClick = onHomeClick,
            shape = RoundedCornerShape(50),
            modifier = Modifier.testTag("top_home_pill")
        ) {
            LiquidGlassCard(shape = RoundedCornerShape(50)) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.dewleaf_flagship_icon_1796747216083),
                        contentDescription = "DewLeaf Home",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                    )
                    Text(
                        text = "DewLeaf",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SpringGlassBox(
                onClick = if (isGoogleActive) onOpenAccountMenu else onGoogleSignIn,
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag(
                    if (isGoogleActive) "header_google_account_button" else "header_google_signin_button"
                )
            ) {
                LiquidGlassCard(shape = RoundedCornerShape(50), strong = true) {
                    Row(
                        modifier = Modifier.padding(
                            start = 6.dp,
                            end = if (isGoogleActive) 6.dp else 12.dp,
                            top = 5.dp,
                            bottom = 5.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!googleAccount.photoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = googleAccount.photoUrl,
                                contentDescription = "Google Account",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, palette.emerald, CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isGoogleActive) palette.emerald.copy(alpha = 0.24f)
                                        else palette.accent.copy(alpha = 0.2f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isGoogleActive) palette.emerald else palette.accent,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (googleAccount.isSignedIn && googleAccount.displayName.isNotBlank()) {
                                        googleAccount.displayName.first().uppercase()
                                    } else {
                                        "G"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isGoogleActive) palette.emerald else palette.accent
                                )
                            }
                        }
                        if (!isGoogleActive) {
                            Text(
                                text = "Sign in",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                        }
                    }
                }
            }

            LiquidGlassCard(shape = CircleShape, strong = true) {
                IconButton(
                    onClick = onToggleDayNight,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .testTag("toggle_day_night_button")
                ) {
                    Icon(
                        imageVector = if (isNight) Icons.Filled.WbSunny else Icons.Filled.NightsStay,
                        contentDescription = if (isNight) "Switch to Golden Dawn" else "Switch to Starlit Night",
                        tint = if (isNight) palette.amber else palette.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
