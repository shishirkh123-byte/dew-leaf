package com.example.ui

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.local.BookmarkEntity
import com.example.data.local.BrowserDatabase
import com.example.data.local.BrowserPreferences
import com.example.data.local.BrowserRepository
import com.example.data.local.BrowserSettings
import com.example.data.local.HistoryEntity
import com.example.download.ActiveDownloadItem
import com.example.download.DownloadOpenResult
import com.example.download.DownloadStatus
import com.example.download.MultiChunkDownloader
import com.example.namaz.NamazNotificationScheduler
import com.example.namaz.NamazScheduleState
import com.example.namaz.NamazTimeCalculator
import com.example.network.BrowserProxyManager
import com.example.network.ProxyRegion
import com.example.network.ProxyState
import com.example.network.ProxyStatus
import com.example.security.GoogleAccountManager
import com.example.security.GoogleAccountState
import com.example.shield.AiPageShieldService
import com.example.shield.ContentShieldEngine
import com.example.shield.ShieldInspectionResult
import com.example.ui.quotes.PeacefulQuote
import com.example.ui.quotes.UpliftingQuotes
import com.example.update.AppUpdateManager
import com.example.update.RemoteAppUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "BrowserViewModel"

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Home",
    val url: String = "",
    val isIncognito: Boolean = false,
    val loadingProgress: Int = 0,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isBlockedPage: Boolean = false,
    val blockedReason: String = "",
    val shieldStatus: String = "Shield Ready",
    val blackoutCount: Int = 0
)

sealed interface WebViewCommand {
    data class LoadUrl(val tabId: String, val url: String) : WebViewCommand
    data class GoBack(val tabId: String) : WebViewCommand
    data class GoForward(val tabId: String) : WebViewCommand
    data class Reload(val tabId: String) : WebViewCommand
    data class InjectJs(val tabId: String, val script: String) : WebViewCommand
    data class FindAll(val tabId: String, val query: String) : WebViewCommand
    data class FindNext(val tabId: String, val forward: Boolean) : WebViewCommand
    data class DisposeTab(val tabId: String) : WebViewCommand
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val database = BrowserDatabase.getInstance(application)
    private val repository = BrowserRepository(database.browserDao())
    private val preferences = BrowserPreferences(application)
    private val downloader = MultiChunkDownloader(application, repository)
    private val aiShield = AiPageShieldService(application)
    private val googleAccountManager = GoogleAccountManager(application)
    private val proxyManager = BrowserProxyManager(application)

    val googleAccount: StateFlow<GoogleAccountState> = googleAccountManager.state
    val proxyState: StateFlow<ProxyState> = proxyManager.state
    val isAiShieldAvailable: Boolean get() = false

    private val _blockedAdsCount = MutableStateFlow(ContentShieldEngine.getBlockedAdsCount())
    val blockedAdsCount: StateFlow<Int> = _blockedAdsCount.asStateFlow()

    val settings: StateFlow<BrowserSettings> = preferences.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BrowserSettings())

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntity>> = repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloads: StateFlow<List<ActiveDownloadItem>> = downloader.activeDownloads

    private val _tabs = MutableStateFlow(listOf(BrowserTab()))
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(_tabs.value.first().id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _activeLoadingProgress = MutableStateFlow(0)
    val activeLoadingProgress: StateFlow<Int> = _activeLoadingProgress.asStateFlow()

    private val progressByTab = mutableMapOf<String, Int>()

    private val _urlBarText = MutableStateFlow("")
    val urlBarText: StateFlow<String> = _urlBarText.asStateFlow()

    private val _isDesktopSite = MutableStateFlow(false)
    val isDesktopSite: StateFlow<Boolean> = _isDesktopSite.asStateFlow()

    private val _showFindBar = MutableStateFlow(false)
    val showFindBar: StateFlow<Boolean> = _showFindBar.asStateFlow()

    private val _findQuery = MutableStateFlow("")
    val findQuery: StateFlow<String> = _findQuery.asStateFlow()

    private val _quoteIndex = MutableStateFlow(0)
    val quoteIndex: StateFlow<Int> = _quoteIndex.asStateFlow()

    private val _namazSchedule = MutableStateFlow(NamazTimeCalculator.computeSchedule(0))
    val namazSchedule: StateFlow<NamazScheduleState> = _namazSchedule.asStateFlow()

    private val _showNamazBanner = MutableStateFlow(false)
    val showNamazBanner: StateFlow<Boolean> = _showNamazBanner.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _aiStatusMessage = MutableStateFlow<String?>(null)
    val aiStatusMessage: StateFlow<String?> = _aiStatusMessage.asStateFlow()

    private val _webViewCommands = MutableSharedFlow<WebViewCommand>(extraBufferCapacity = 32)
    val webViewCommands = _webViewCommands.asSharedFlow()

    private val _availableUpdate = MutableStateFlow<RemoteAppUpdate?>(null)
    val availableUpdate: StateFlow<RemoteAppUpdate?> = _availableUpdate.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _updateCheckStatus = MutableStateFlow<String?>(null)
    val updateCheckStatus: StateFlow<String?> = _updateCheckStatus.asStateFlow()

    private val _shouldPromptNotificationPermission = MutableStateFlow(false)
    val shouldPromptNotificationPermission: StateFlow<Boolean> = _shouldPromptNotificationPermission.asStateFlow()

    private val inspectedUrlsByTab = mutableMapOf<String, String>()
    private val inspectionJobs = mutableMapOf<String, Job>()
    private var bannerAutoHideJob: Job? = null
    private var toastAutoHideJob: Job? = null
    private var aiNoticeAutoHideJob: Job? = null
    private var updateCheckJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val quickHosts = listOf(
                "www.google.com",
                "m.youtube.com",
                "www.youtube.com",
                "i.ytimg.com",
                "github.com",
                "f-droid.org",
                "quran.com"
            )
            quickHosts.forEach { host ->
                runCatching { java.net.InetAddress.getAllByName(host) }
            }
        }

        googleAccountManager.initialize(viewModelScope)

        viewModelScope.launch {
            val initialBookmarks = repository.bookmarks.first()
            repository.seedDefaultBookmarksIfEmpty(initialBookmarks.size)
        }

        viewModelScope.launch {
            preferences.settings.collect { s ->
                _namazSchedule.value = NamazTimeCalculator.computeSchedule(s.selectedCityIndex)
                NamazNotificationScheduler.scheduleDailyReminders(
                    context = getApplication(),
                    cityIndex = s.selectedCityIndex,
                    enabled = s.namazNotificationsEnabled
                )
                AppUpdateManager.schedulePeriodicChecks(
                    context = getApplication(),
                    enabled = AppUpdateManager.effectiveFeedUrl(getApplication(), s.updateFeedUrl).isNotBlank()
                )
            }
        }

        // Silent startup update check if update.json URL is configured
        updateCheckJob = viewModelScope.launch {
            delay(600)
            val s = preferences.settings.first()
            if (!s.hasPromptedNotificationPermission) {
                _shouldPromptNotificationPermission.value = true
            }
            val feedUrl = AppUpdateManager.effectiveFeedUrl(getApplication(), s.updateFeedUrl)
            if (feedUrl.isNotBlank()) {
                checkForAppUpdates(feedUrl = feedUrl, manual = false)
            }
        }

        // Refresh Namaz countdown every 20 seconds
        viewModelScope.launch {
            while (isActive) {
                delay(20_000)
                val cityIdx = settings.value.selectedCityIndex
                _namazSchedule.value = NamazTimeCalculator.computeSchedule(cityIdx)
            }
        }
    }

    fun refreshGoogleSession() {
        googleAccountManager.refreshFromCurrentState()
    }

    fun signInWithGoogle(activity: Activity?) {
        googleAccountManager.signInWithGoogle(
            activity = activity,
            scope = viewModelScope,
            onOpenWebSignIn = { signInUrl ->
                navigateTo(signInUrl)
            },
            onSuccess = { msg -> showToast(msg) },
            onError = { err -> showToast(err) }
        )
    }

    fun signOutGoogle() {
        googleAccountManager.signOut(viewModelScope) {
            showToast("Signed out of Google")
        }
    }

    fun selectProxyRegion(region: ProxyRegion) {
        proxyManager.selectRegion(region)
    }

    fun toggleProxyConnection(region: ProxyRegion = proxyState.value.selectedRegion, forceReconnect: Boolean = false) {
        val current = proxyState.value
        viewModelScope.launch {
            if (!forceReconnect && (current.status == ProxyStatus.CONNECTED || current.status == ProxyStatus.CONNECTING)) {
                proxyManager.disconnect()
                reloadIfWebOpen()
                showToast("Proxy OFF · Direct connection")
            } else {
                showToast("Verifying ${region.label} HTTPS proxy…")
                val result = proxyManager.connectRegion(region)
                result.onSuccess { candidate ->
                    reloadIfWebOpen()
                    val code = candidate.exitCountryCode.ifBlank { region.label }
                    val ip = candidate.exitIp.ifBlank { candidate.display }
                    showToast("Proxy ON: $code · $ip (${candidate.latencyMs}ms)")
                }.onFailure { err ->
                    showToast(err.message ?: "No free proxy passed HTTPS check")
                }
            }
        }
    }

    fun connectCustomProxy(rawInput: String) {
        viewModelScope.launch {
            showToast("Verifying custom HTTPS proxy…")
            val result = proxyManager.connectCustomProxy(rawInput)
            result.onSuccess { candidate ->
                reloadIfWebOpen()
                val code = candidate.exitCountryCode.ifBlank { "Custom" }
                val ip = candidate.exitIp.ifBlank { candidate.display }
                showToast("Proxy ON: $code · $ip (${candidate.latencyMs}ms)")
            }.onFailure { err ->
                showToast(err.message ?: "Custom proxy failed HTTPS check")
            }
        }
    }

    fun disconnectProxy() {
        viewModelScope.launch {
            proxyManager.disconnect()
            reloadIfWebOpen()
            showToast("Proxy OFF · Direct connection")
        }
    }

    private fun reloadIfWebOpen() {
        val tab = getActiveTab()
        if (tab.url.isNotBlank() && !tab.isBlockedPage) {
            _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun onResourceBlocked() {
        _blockedAdsCount.value = ContentShieldEngine.incrementBlockedAds()
    }

    fun getCurrentQuote(index: Int): PeacefulQuote =
        UpliftingQuotes.items[index % UpliftingQuotes.items.size]

    fun cycleQuote() {
        _quoteIndex.update { (it + 1) % UpliftingQuotes.items.size }
    }

    fun getActiveTab(): BrowserTab =
        _tabs.value.firstOrNull { it.id == _activeTabId.value } ?: _tabs.value.first()

    fun onUrlBarTextChanged(value: String) {
        _urlBarText.value = value
    }

    fun submitUrlOrSearch(rawInput: String) {
        val resolved = ContentShieldEngine.enforceSafeSearchIfNeeded(rawInput)
        if (resolved.isBlank()) return
        navigateTo(resolved)
    }

    fun navigateTo(url: String, inNewTab: Boolean = false) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return

        if (ContentShieldEngine.isStrictlyAdultUrl(cleanUrl)) {
            val targetId = if (inNewTab) createNewTab(openHome = false, initialUrl = cleanUrl) else _activeTabId.value
            updateTab(targetId) {
                it.copy(
                    url = cleanUrl,
                    title = "Blocked by Clean Shield",
                    isBlockedPage = true,
                    blockedReason = "Restricted 18+ domain blocked automatically.",
                    isLoading = false,
                    shieldStatus = "18+ Blocked"
                )
            }
            _urlBarText.value = cleanUrl
            showToast("Blocked 18+ site safely")
            return
        }

        val targetId = if (inNewTab) createNewTab(openHome = false, initialUrl = cleanUrl) else _activeTabId.value
        inspectedUrlsByTab.remove(targetId)
        _aiStatusMessage.value = null
        // Pre-resolve target host DNS asynchronously so TLS/TCP connect starts immediately
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val host = android.net.Uri.parse(cleanUrl).host
                if (!host.isNullOrBlank()) {
                    java.net.InetAddress.getAllByName(host)
                }
            }
        }
        progressByTab[targetId] = 12
        if (targetId == _activeTabId.value) {
            _activeLoadingProgress.value = 12
        }
        updateTab(targetId) {
            it.copy(
                url = cleanUrl,
                isBlockedPage = false,
                blockedReason = "",
                shieldStatus = "Scanning…"
            )
        }
        _urlBarText.value = cleanUrl
        _webViewCommands.tryEmit(WebViewCommand.LoadUrl(targetId, cleanUrl))
    }

    fun goHome() {
        val id = _activeTabId.value
        inspectionJobs[id]?.cancel()
        inspectedUrlsByTab.remove(id)
        progressByTab[id] = 0
        _activeLoadingProgress.value = 0
        _aiStatusMessage.value = null
        updateTab(id) {
            it.copy(
                url = "",
                title = "Home",
                isBlockedPage = false,
                blockedReason = "",
                isLoading = false,
                loadingProgress = 0,
                shieldStatus = "Shield Ready",
                blackoutCount = 0
            )
        }
        _urlBarText.value = ""
        _showFindBar.value = false
    }

    fun navigateBack() {
        val tab = getActiveTab()
        if (tab.url.isBlank()) return
        if (tab.canGoBack) {
            _webViewCommands.tryEmit(WebViewCommand.GoBack(tab.id))
        } else {
            goHome()
        }
    }

    fun navigateForward() {
        val tab = getActiveTab()
        if (tab.canGoForward) {
            _webViewCommands.tryEmit(WebViewCommand.GoForward(tab.id))
        }
    }

    fun reloadCurrentTab() {
        val tab = getActiveTab()
        if (tab.url.isBlank()) {
            cycleQuote()
            showToast("Refreshed")
        } else {
            inspectedUrlsByTab.remove(tab.id)
            _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun createNewTab(openHome: Boolean = true, initialUrl: String = ""): String {
        val newTab = BrowserTab(url = initialUrl, isIncognito = false)
        _tabs.update { it + newTab }
        _activeTabId.value = newTab.id
        if (openHome && initialUrl.isBlank()) {
            _urlBarText.value = ""
        } else if (initialUrl.isNotBlank()) {
            _urlBarText.value = initialUrl
        }
        return newTab.id
    }

    fun switchToTab(tabId: String) {
        if (_tabs.value.none { it.id == tabId }) return
        _activeTabId.value = tabId
        _activeLoadingProgress.value = progressByTab[tabId] ?: 0
        val tab = getActiveTab()
        _urlBarText.value = tab.url
    }

    fun closeTab(tabId: String) {
        inspectionJobs[tabId]?.cancel()
        inspectedUrlsByTab.remove(tabId)
        progressByTab.remove(tabId)
        _webViewCommands.tryEmit(WebViewCommand.DisposeTab(tabId))

        val current = _tabs.value
        if (current.size <= 1) {
            val fresh = BrowserTab()
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
            _activeLoadingProgress.value = 0
            _urlBarText.value = ""
            return
        }

        val idx = current.indexOfFirst { it.id == tabId }
        val updated = current.filterNot { it.id == tabId }
        _tabs.value = updated
        if (_activeTabId.value == tabId) {
            val nextIdx = (idx - 1).coerceIn(0, updated.lastIndex)
            val nextTab = updated[nextIdx]
            _activeTabId.value = nextTab.id
            _activeLoadingProgress.value = progressByTab[nextTab.id] ?: 0
            _urlBarText.value = nextTab.url
        }
    }

    fun closeAllTabs() {
        _tabs.value.forEach { tab ->
            inspectionJobs[tab.id]?.cancel()
            inspectedUrlsByTab.remove(tab.id)
            progressByTab.remove(tab.id)
            _webViewCommands.tryEmit(WebViewCommand.DisposeTab(tab.id))
        }
        val fresh = BrowserTab()
        _tabs.value = listOf(fresh)
        _activeTabId.value = fresh.id
        _activeLoadingProgress.value = 0
        _urlBarText.value = ""
        showToast("All tabs closed")
    }

    fun toggleDesktopSite() {
        _isDesktopSite.update { !it }
        val tab = getActiveTab()
        if (tab.url.isNotBlank()) {
            _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
        showToast(if (_isDesktopSite.value) "Desktop Site ON" else "Mobile View ON")
    }

    fun toggleDayNightScene() {
        viewModelScope.launch {
            val next = !settings.value.isNightScene
            preferences.setNightScene(next)
            showToast(if (next) "Starlit Night Mode" else "Golden Dawn Mode")
        }
    }

    fun toggleAiShield() {
        viewModelScope.launch {
            val next = !settings.value.aiShieldEnabled
            preferences.setAiShieldEnabled(next)
            showToast(if (next) "AI Visual Shield ON" else "AI Visual Shield OFF")
        }
    }

    fun toggleAdBlock() {
        viewModelScope.launch {
            val next = !settings.value.adBlockEnabled
            preferences.setAdBlockEnabled(next)
            showToast(if (next) "Ad Blocker ON" else "Ad Blocker OFF")
        }
    }

    fun toggleAutoHideBottomBar() {
        viewModelScope.launch {
            val next = !settings.value.autoHideBottomBar
            preferences.setAutoHideBottomBar(next)
            showToast(if (next) "Auto-hide Bar ON" else "Bottom Bar Always Visible")
        }
    }

    fun toggleNamazNotifications() {
        viewModelScope.launch {
            val next = !settings.value.namazNotificationsEnabled
            preferences.setNamazNotificationsEnabled(next)
            showToast(if (next) "Namaz Alerts ON" else "Namaz Alerts OFF")
        }
    }

    fun selectNamazCity(index: Int) {
        viewModelScope.launch {
            preferences.setCityIndex(index)
            val city = NamazTimeCalculator.supportedCities.getOrElse(index) {
                NamazTimeCalculator.supportedCities[0]
            }
            showToast("Namaz city: ${city.name}")
        }
    }

    fun onWebPageProgress(tabId: String, progress: Int) {
        val clamped = progress.coerceIn(0, 100)
        if (progressByTab[tabId] == clamped) return
        progressByTab[tabId] = clamped
        if (tabId == _activeTabId.value) {
            _activeLoadingProgress.value = clamped
        }
    }

    fun onWebPageMetadataUpdate(
        tabId: String,
        url: String,
        title: String,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        val current = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val effectiveTitle = title.ifBlank { current.title.ifBlank { url.removePrefix("https://").removePrefix("http://") } }
        if (current.url == url &&
            current.title == effectiveTitle &&
            current.canGoBack == canGoBack &&
            current.canGoForward == canGoForward
        ) {
            return
        }

        updateTab(tabId) {
            it.copy(
                url = url,
                title = effectiveTitle,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
        if (tabId == _activeTabId.value && current.url != url) {
            _urlBarText.value = url
        }
    }

    fun recoverFromRendererCrash(tabId: String) {
        val current = _tabs.value.firstOrNull { it.id == tabId } ?: return
        showToast("Recovered heavy page automatically")
        if (current.url.isNotBlank()) {
            _webViewCommands.tryEmit(WebViewCommand.LoadUrl(tabId, current.url))
        }
    }

    fun onWebPageFinished(
        tabId: String,
        url: String,
        title: String,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        onWebPageMetadataUpdate(tabId, url, title, canGoBack, canGoForward)
        progressByTab[tabId] = 100
        if (tabId == _activeTabId.value) {
            _activeLoadingProgress.value = 100
        }

        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (!tab.isIncognito && url.startsWith("http")) {
            viewModelScope.launch {
                repository.addHistory(title.ifBlank { url }, url)
            }
        }
    }

    fun inspectRenderedPage(
        tabId: String,
        url: String,
        domPayloadJson: String,
        viewportBitmap: Bitmap?
    ) {
        if (!settings.value.aiShieldEnabled) {
            viewportBitmap?.recycle()
            updateTab(tabId) { it.copy(shieldStatus = "AI Shield Off") }
            return
        }
        if (ContentShieldEngine.isTrustedFastHost(url)) {
            viewportBitmap?.recycle()
            _aiStatusMessage.value = null
            updateTab(tabId) { it.copy(shieldStatus = "Shield Verified", blackoutCount = 0) }
            return
        }
        if (inspectedUrlsByTab[tabId] == url) {
            viewportBitmap?.recycle()
            return
        }
        inspectedUrlsByTab[tabId] = url
        inspectionJobs[tabId]?.cancel()

        updateTab(tabId) { it.copy(shieldStatus = "AI Scanning…") }

        inspectionJobs[tabId] = viewModelScope.launch {
            try {
                val result = aiShield.inspectPage(domPayloadJson, viewportBitmap)
                when (result) {
                    is ShieldInspectionResult.Clean -> {
                        _aiStatusMessage.value = null
                        updateTab(tabId) {
                            it.copy(shieldStatus = "AI Clean", blackoutCount = 0)
                        }
                    }
                    is ShieldInspectionResult.BlackoutElements -> {
                        _aiStatusMessage.value = null
                        val script = ContentShieldEngine.buildBlackoutScript(result.elementIds)
                        _webViewCommands.tryEmit(WebViewCommand.InjectJs(tabId, script))
                        updateTab(tabId) {
                            it.copy(
                                shieldStatus = "AI Shielded (${result.elementIds.size})",
                                blackoutCount = result.elementIds.size
                            )
                        }
                    }
                    is ShieldInspectionResult.BlockEntirePage -> {
                        _aiStatusMessage.value = null
                        updateTab(tabId) {
                            it.copy(
                                isBlockedPage = true,
                                blockedReason = result.reason.ifBlank { "18+ restricted content detected by AI Shield." },
                                shieldStatus = "AI Blocked 18+"
                            )
                        }
                    }
                    is ShieldInspectionResult.LocalShieldOnly -> {
                        _aiStatusMessage.value = null
                        updateTab(tabId) { it.copy(shieldStatus = "Local Shield Active") }
                    }
                    is ShieldInspectionResult.Error -> {
                        Log.e(TAG, "AI shield inspection error: ${result.message}")
                        updateTab(tabId) { it.copy(shieldStatus = "Local Shield Active") }
                        showAiNotice(result.message)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                viewportBitmap?.recycle()
            }
        }
    }

    private fun showAiNotice(message: String) {
        _aiStatusMessage.value = message
        aiNoticeAutoHideJob?.cancel()
        aiNoticeAutoHideJob = viewModelScope.launch {
            delay(3500)
            _aiStatusMessage.value = null
        }
    }

    fun bookmarkCurrentPage() {
        val tab = getActiveTab()
        if (tab.url.isBlank()) {
            showToast("Open a website first to bookmark")
            return
        }
        viewModelScope.launch {
            val added = repository.toggleBookmark(tab.title, tab.url)
            showToast(if (added) "Page bookmarked" else "Bookmark removed")
        }
    }

    fun removeBookmark(id: Long) {
        viewModelScope.launch { repository.removeBookmark(id) }
    }

    fun removeHistoryItem(id: Long) {
        viewModelScope.launch { repository.removeHistoryItem(id) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            showToast("History cleared")
        }
    }

    fun startFastDownload(
        url: String,
        contentDisposition: String? = null,
        mimeType: String? = null,
        userAgent: String? = null,
        refererUrl: String? = null
    ) {
        val item = downloader.startDownload(url, contentDisposition, mimeType, userAgent, refererUrl)
        showToast("Download started: ${item.filename}")
    }

    fun pauseDownload(id: String) = downloader.pauseDownload(id)
    fun resumeDownload(id: String) = downloader.resumeDownload(id)
    fun removeDownload(id: String) = downloader.removeDownload(id)

    fun openDownloadedFile(item: ActiveDownloadItem) {
        viewModelScope.launch {
            when (downloader.openDownloadedFileAsync(item)) {
                DownloadOpenResult.OPENED -> Unit
                DownloadOpenResult.APK_OPENED_FILES ->
                    showToast("Tap ${item.filename} inside Downloads to install")
                DownloadOpenResult.OPENED_FOLDER ->
                    showToast("Saved in Download/${item.filename}")
                DownloadOpenResult.FAILED ->
                    showToast("Saved in device Download/${item.filename}")
            }
        }
    }

    fun toggleFindBar() {
        val next = !_showFindBar.value
        _showFindBar.value = next
        if (!next) {
            _findQuery.value = ""
            _webViewCommands.tryEmit(WebViewCommand.FindAll(getActiveTab().id, ""))
        }
    }

    fun updateFindQuery(query: String) {
        _findQuery.value = query
        _webViewCommands.tryEmit(WebViewCommand.FindAll(getActiveTab().id, query))
    }

    fun findNext(forward: Boolean) {
        _webViewCommands.tryEmit(WebViewCommand.FindNext(getActiveTab().id, forward))
    }

    fun triggerNamazAlertTest() {
        val schedule = _namazSchedule.value
        _showNamazBanner.value = true
        NamazNotificationScheduler.playGentleChime()
        NamazNotificationScheduler.postNotification(
            context = getApplication(),
            waqtName = schedule.nextWaqt.name,
            displayTime = schedule.nextWaqt.displayTime,
            cityName = schedule.city.name
        )
        bannerAutoHideJob?.cancel()
        bannerAutoHideJob = viewModelScope.launch {
            delay(5000)
            _showNamazBanner.value = false
        }
    }

    fun dismissNamazBanner() {
        bannerAutoHideJob?.cancel()
        _showNamazBanner.value = false
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
        toastAutoHideJob?.cancel()
        toastAutoHideJob = viewModelScope.launch {
            delay(2400)
            _toastMessage.value = null
        }
    }

    fun markNotificationPermissionPrompted() {
        _shouldPromptNotificationPermission.value = false
        viewModelScope.launch {
            preferences.setHasPromptedNotificationPermission(true)
        }
    }

    fun onUpdateNotificationPermissionGranted() {
        viewModelScope.launch {
            val pendingUpdate = _availableUpdate.value
            if (pendingUpdate != null && AppUpdateManager.isNewerVersion(pendingUpdate.versionCode)) {
                val posted = AppUpdateManager.postUpdateNotification(getApplication(), pendingUpdate)
                if (posted) {
                    preferences.setLastNotifiedUpdateCode(pendingUpdate.versionCode)
                    _updateCheckStatus.value =
                        "Update ready: v${pendingUpdate.versionName} (code ${pendingUpdate.versionCode}) — notification sent"
                }
            } else {
                val s = preferences.settings.first()
                val feedUrl = AppUpdateManager.effectiveFeedUrl(getApplication(), s.updateFeedUrl)
                if (feedUrl.isNotBlank()) {
                    checkForAppUpdates(feedUrl = feedUrl, manual = true)
                }
            }
        }
    }

    fun saveAndCheckUpdateFeed(feedUrlInput: String) {
        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch {
            val normalized = AppUpdateManager.normalizeFeedUrl(feedUrlInput)
            preferences.setUpdateFeedUrl(normalized)
            val effective = AppUpdateManager.effectiveFeedUrl(getApplication(), normalized)
            AppUpdateManager.schedulePeriodicChecks(getApplication(), effective.isNotBlank())
            if (effective.isBlank()) {
                val msg = "Enter your GitHub raw update.json URL first"
                _updateCheckStatus.value = msg
                showToast(msg)
            } else {
                checkForAppUpdates(feedUrl = effective, manual = true)
            }
        }
    }

    fun resetUpdateFeedToDefault() {
        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch {
            preferences.setUpdateFeedUrl("")
            val defaultUrl = AppUpdateManager.defaultFeedUrl(getApplication())
            AppUpdateManager.schedulePeriodicChecks(getApplication(), defaultUrl.isNotBlank())
            if (defaultUrl.isNotBlank()) {
                checkForAppUpdates(feedUrl = defaultUrl, manual = true)
            }
        }
    }

    fun dismissAvailableUpdate() {
        _availableUpdate.value = null
    }

    fun triggerUpdateDownloadFromIntent(onOpenDownloads: () -> Unit) {
        viewModelScope.launch {
            val current = _availableUpdate.value
            if (current != null && AppUpdateManager.isNewerVersion(current.versionCode)) {
                downloadUpdateApk(current, onOpenDownloads)
                return@launch
            }
            val feedUrl = AppUpdateManager.defaultFeedUrl(getApplication())
            if (feedUrl.isBlank()) return@launch
            val remote = AppUpdateManager.fetchManifest(feedUrl).getOrNull()
            if (remote != null && AppUpdateManager.isNewerVersion(remote.versionCode)) {
                _availableUpdate.value = remote
                downloadUpdateApk(remote, onOpenDownloads)
            }
        }
    }

    fun downloadUpdateApk(update: RemoteAppUpdate, onOpenDownloads: () -> Unit) {
        viewModelScope.launch {
            showToast("Preparing DewLeaf v${update.versionName} download…")
            val resolved = AppUpdateManager.resolveDirectApkDownload(update.apkUrl)
            resolved.onSuccess { directApkUrl ->
                val started = downloader.startDownload(
                    url = directApkUrl,
                    contentDisposition = "attachment; filename=\"DewLeaf-v${update.versionName}.apk\"",
                    mimeType = "application/vnd.android.package-archive",
                    overrideFilename = "DewLeaf-v${update.versionName}.apk"
                )
                if (!update.forceUpdate) {
                    _availableUpdate.value = null
                }
                _updateCheckStatus.value = "Downloading DewLeaf v${update.versionName} APK in Downloads…"
                onOpenDownloads()
                showToast("Downloading DewLeaf v${update.versionName} APK…")

                val finishedList = downloader.activeDownloads.first { list ->
                    val current = list.firstOrNull { it.id == started.id }
                    current == null ||
                        current.status == DownloadStatus.COMPLETED ||
                        current.status == DownloadStatus.FAILED
                }
                val finished = finishedList.firstOrNull { it.id == started.id }
                if (finished != null && finished.status == DownloadStatus.COMPLETED) {
                    _updateCheckStatus.value = "DewLeaf v${update.versionName} ready — tap Install"
                    val openResult = downloader.openDownloadedFileAsync(finished)
                    if (openResult != DownloadOpenResult.OPENED) {
                        showToast("Saved in Download/${finished.filename} — tap it in My Files to install")
                    }
                }
            }.onFailure { err ->
                val msg = err.message.orEmpty()
                if (!update.forceUpdate) {
                    _availableUpdate.value = null
                }
                if (msg.startsWith("WEB_URL:")) {
                    val webUrl = msg.removePrefix("WEB_URL:")
                    navigateTo(webUrl)
                } else {
                    val notice =
                        "No APK release uploaded on GitHub yet — upload your DewLeaf APK in GitHub Releases to enable direct auto-download."
                    _updateCheckStatus.value = notice
                    showToast("No APK uploaded in GitHub Releases yet")
                }
            }
        }
    }

    private suspend fun checkForAppUpdates(feedUrl: String, manual: Boolean) {
        _isCheckingUpdate.value = true
        if (manual) {
            _updateCheckStatus.value = "Checking GitHub update.json…"
        }
        try {
            val result = AppUpdateManager.fetchManifest(feedUrl)
            result.onSuccess { remote ->
                if (remote != null && AppUpdateManager.isNewerVersion(remote.versionCode)) {
                    _availableUpdate.value = remote
                    val currentSettings = preferences.settings.first()
                    if (remote.versionCode > currentSettings.lastNotifiedUpdateCode || manual) {
                        val posted = AppUpdateManager.postUpdateNotification(getApplication(), remote)
                        if (posted) {
                            preferences.setLastNotifiedUpdateCode(remote.versionCode)
                            _updateCheckStatus.value =
                                "Update ready: v${remote.versionName} (code ${remote.versionCode}) — notification sent"
                        } else {
                            val msg =
                                "Update found: v${remote.versionName} (code ${remote.versionCode}) — allow notifications to get alerts"
                            _updateCheckStatus.value = msg
                            if (manual) showToast(msg)
                        }
                    } else {
                        _updateCheckStatus.value =
                            "Update available: v${remote.versionName} (code ${remote.versionCode})"
                    }
                } else if (remote != null) {
                    val statusMsg =
                        "Up to date: installed v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}), GitHub has code ${remote.versionCode}"
                    _updateCheckStatus.value = statusMsg
                    if (manual) {
                        showToast("Up to date: GitHub update.json has code ${remote.versionCode}")
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val rawErr = err.message ?: "Network error"
                val statusMsg = if (rawErr.contains("HTTP 404", ignoreCase = true)) {
                    "Check failed (HTTP 404) — make sure dew-leaf repo is Public & update.json is on main"
                } else {
                    "Update check failed: $rawErr"
                }
                _updateCheckStatus.value = statusMsg
                if (manual) {
                    showToast(statusMsg)
                }
            }
        } finally {
            _isCheckingUpdate.value = false
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _tabs.update { list ->
            list.map { if (it.id == tabId) transform(it) else it }
        }
    }
}
