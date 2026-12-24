package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.data.local.BookmarkEntity
import com.example.data.local.BrowserSettings
import com.example.data.local.HistoryEntity
import com.example.download.ActiveDownloadItem
import com.example.download.DownloadStatus
import com.example.namaz.NamazTimeCalculator
import com.example.network.BrowserProxyManager
import com.example.network.ProxyRegion
import com.example.network.ProxyState
import com.example.network.ProxyStatus
import com.example.security.GOOGLE_ADD_ACCOUNT_URL
import com.example.security.GOOGLE_MANAGE_ACCOUNT_URL
import com.example.security.GOOGLE_PASSWORDS_URL
import com.example.security.GoogleAccountState
import com.example.ui.BrowserTab
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalNoorGlassPalette
import com.example.update.AppUpdateManager
import com.example.update.RemoteAppUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val SheetTopShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

@Composable
private fun FastGlassBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalNoorGlassPalette.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(durationMillis = 170)),
        exit = fadeOut(animationSpec = tween(durationMillis = 150))
    ) {
        var dragOffsetPx by remember(visible) { mutableFloatStateOf(0f) }
        val scrimInteraction = remember { MutableInteractionSource() }
        val sheetInteraction = remember { MutableInteractionSource() }
        val dragState = rememberDraggableState { delta ->
            dragOffsetPx = (dragOffsetPx + delta).coerceAtLeast(0f)
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.50f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = onDismiss
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = 680.dp)
                    .animateEnterExit(
                        enter = slideInVertically(
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                        ) { it },
                        exit = slideOutVertically(
                            animationSpec = tween(durationMillis = 160, easing = FastOutLinearInEasing)
                        ) { it }
                    )
                    .graphicsLayer { translationY = dragOffsetPx }
                    .clip(SheetTopShape)
                    .background(palette.glassSheet.copy(alpha = 0.96f))
                    .border(1.dp, palette.glassBorder, SheetTopShape)
                    .clickable(
                        interactionSource = sheetInteraction,
                        indication = null,
                        onClick = {}
                    )
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = dragState,
                            onDragStopped = {
                                if (dragOffsetPx > 110f) onDismiss() else dragOffsetPx = 0f
                            }
                        )
                        .padding(top = 10.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(palette.textMuted.copy(alpha = 0.45f))
                    )
                }
                content()
            }
        }
    }
}

@Composable
fun DownloadsBottomSheet(
    visible: Boolean,
    downloads: List<ActiveDownloadItem>,
    onStartDirectDownload: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRemove: (String) -> Unit,
    onOpenFile: (ActiveDownloadItem) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNoorGlassPalette.current
    var directUrl by remember { mutableStateOf("") }

    FastGlassBottomSheet(
        visible = visible,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(
                    text = stringResource(R.string.downloads_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary
                )
                Text(
                    text = stringResource(R.string.downloads_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = directUrl,
                    onValueChange = { directUrl = it },
                    singleLine = true,
                    placeholder = { Text("Paste direct file or APK URL…", fontSize = 12.sp) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("direct_download_url_input")
                )
                Button(
                    onClick = {
                        if (directUrl.isNotBlank()) {
                            val normalized = if (directUrl.startsWith("http")) directUrl.trim() else "https://${directUrl.trim()}"
                            onStartDirectDownload(normalized)
                            directUrl = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = Color(0xFF050811)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("start_direct_download_button")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = "Start Download", modifier = Modifier.size(18.dp))
                }
            }

            if (downloads.isEmpty()) {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "No downloads yet",
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Tap any file/APK download link on a website or paste a URL above for 8-stream acceleration.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(downloads, key = { it.id }) { item ->
                        DownloadProgressCard(
                            item = item,
                            onPause = { onPause(item.id) },
                            onResume = { onResume(item.id) },
                            onRemove = { onRemove(item.id) },
                            onOpen = { onOpenFile(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadProgressCard(
    item: ActiveDownloadItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    onOpen: () -> Unit
) {
    val palette = LocalNoorGlassPalette.current
    val totalPct = if (item.totalBytes > 0) {
        ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
    } else if (item.status == DownloadStatus.COMPLETED) 100 else 0

    val speedLabel = formatSpeed(item.speedBytesPerSec)
    val sizeLabel = "${formatBytes(item.downloadedBytes)} / ${if (item.totalBytes > 0) formatBytes(item.totalBytes) else "…"}"

    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = item.status == DownloadStatus.COMPLETED, onClick = onOpen)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.filename,
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when (item.status) {
                            DownloadStatus.PROBING -> "Probing server for 8-chunk ranges…"
                            DownloadStatus.DOWNLOADING -> "⚡ $speedLabel • $sizeLabel ($totalPct%)"
                            DownloadStatus.MERGING -> "Merging 8 parallel streams…"
                            DownloadStatus.PAUSED -> "Paused • $sizeLabel ($totalPct%)"
                            DownloadStatus.COMPLETED -> "Completed • ${formatBytes(item.downloadedBytes)} • Tap to open"
                            DownloadStatus.FAILED -> item.errorMessage ?: "Download failed"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = when (item.status) {
                            DownloadStatus.COMPLETED -> palette.emerald
                            DownloadStatus.FAILED -> Color(0xFFF43F5E)
                            else -> palette.accent
                        },
                        fontSize = 11.sp
                    )
                }

                when (item.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.PROBING -> {
                        IconButton(
                            onClick = onPause,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Pause, contentDescription = "Pause Download", tint = palette.textPrimary)
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        IconButton(
                            onClick = onResume,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Resume Download", tint = palette.accent)
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        Button(
                            onClick = onOpen,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.emerald,
                                contentColor = Color(0xFF050811)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = if (item.filename.endsWith(".apk", ignoreCase = true)) "Install" else "Open",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    else -> {}
                }

                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = "Remove Download", tint = palette.textMuted)
                }
            }

            // 8 Parallel Stream Bars
            val completedChunkBrush = remember(palette) {
                Brush.horizontalGradient(listOf(palette.emerald, palette.emerald))
            }
            val activeChunkBrush = remember(palette) {
                Brush.horizontalGradient(listOf(palette.accent, Color(0xFF818CF8)))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item.chunkProgress.forEach { frac ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.textMuted.copy(alpha = 0.22f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(
                                    if (item.status == DownloadStatus.COMPLETED) completedChunkBrush
                                    else activeChunkBrush
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TabsBottomSheet(
    visible: Boolean,
    tabs: List<BrowserTab>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCloseAllTabs: () -> Unit,
    onNewTab: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNoorGlassPalette.current

    FastGlassBottomSheet(
        visible = visible,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Open Tabs (${tabs.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (tabs.size > 1) {
                        TextButton(
                            onClick = onCloseAllTabs,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("close_all_tabs_button")
                        ) {
                            Text(
                                text = "Close all",
                                color = Color(0xFFFB7185),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Button(
                        onClick = onNewTab,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = Color(0xFF050811)
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("new_tab_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("New Tab", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 380.dp)
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val isCurrent = tab.id == activeTabId
                    val domainLabel = remember(tab.url) {
                        if (tab.url.isBlank()) "Home"
                        else runCatching { Uri.parse(tab.url).host.orEmpty() }
                            .getOrDefault("")
                            .removePrefix("www.")
                            .ifBlank { tab.url }
                    }
                    LiquidGlassCard(
                        borderTint = if (isCurrent) palette.accent else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clickable { onSelectTab(tab.id) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, top = 6.dp, bottom = 12.dp, end = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (isCurrent) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(palette.accent)
                                        )
                                    }
                                    Text(
                                        text = tab.title.ifBlank { domainLabel },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isCurrent) palette.accent else palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onCloseTab(tab.id) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("close_tab_button")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(palette.textMuted.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Close Tab",
                                            tint = palette.textPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = domainLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BrowserMenuSheet(
    visible: Boolean,
    settings: BrowserSettings,
    isDesktopSite: Boolean,
    blockedAdsCount: Int,
    proxyState: ProxyState,
    isCheckingUpdate: Boolean,
    updateCheckStatus: String?,
    availableUpdate: RemoteAppUpdate?,
    historyCount: Int,
    bookmarks: List<BookmarkEntity>,
    googleAccount: GoogleAccountState,
    onGoogleSignIn: () -> Unit,
    onGoogleSignOut: () -> Unit,
    onSelectProxyRegion: (ProxyRegion) -> Unit,
    onToggleProxy: (ProxyRegion) -> Unit,
    onSwitchProxyRegion: (ProxyRegion) -> Unit = onToggleProxy,
    onConnectCustomProxy: (String) -> Unit,
    onToggleDesktopSite: () -> Unit,
    onToggleDayNight: () -> Unit,
    onToggleAdBlock: () -> Unit,
    onToggleAutoHideBar: () -> Unit,
    onToggleNamazNotifs: () -> Unit,
    onOpenFindInPage: () -> Unit,
    onOpenHistoryLayer: () -> Unit,
    onSelectCity: (Int) -> Unit,
    onOpenUrl: (String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateRelease: (RemoteAppUpdate) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNoorGlassPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    var notificationsAllowed by remember { mutableStateOf(true) }
    var showCustomProxyField by remember { mutableStateOf(false) }
    var customProxyInput by remember { mutableStateOf("") }

    LaunchedEffect(context, visible) {
        if (visible) {
            notificationsAllowed = withContext(Dispatchers.IO) {
                AppUpdateManager.areNotificationsEnabled(context)
            }
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                coroutineScope.launch {
                    notificationsAllowed = withContext(Dispatchers.IO) {
                        AppUpdateManager.areNotificationsEnabled(context)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    FastGlassBottomSheet(
        visible = visible,
        onDismiss = onDismiss
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "menu_header") {
                Text(
                    text = stringResource(R.string.browser_controls_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary
                )
            }

            item(key = "google_account_card") {
                val hasActiveGoogle = googleAccount.isSignedIn || googleAccount.isWebSessionSignedIn
                LiquidGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("menu_google_account_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!googleAccount.photoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = googleAccount.photoUrl,
                                    contentDescription = "Google Profile Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, palette.emerald.copy(alpha = 0.6f), CircleShape)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (hasActiveGoogle) palette.emerald.copy(alpha = 0.22f)
                                            else palette.accent.copy(alpha = 0.18f)
                                        )
                                        .border(
                                            1.dp,
                                            if (hasActiveGoogle) palette.emerald.copy(alpha = 0.55f)
                                            else palette.accent.copy(alpha = 0.45f),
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
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (hasActiveGoogle) palette.emerald else palette.accent
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        googleAccount.isSignedIn ->
                                            googleAccount.displayName.ifBlank { "Google Account" }
                                        googleAccount.isWebSessionSignedIn ->
                                            "Google Account"
                                        else ->
                                            stringResource(R.string.sign_in_with_google)
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when {
                                        googleAccount.isSignedIn ->
                                            googleAccount.email.ifBlank { "Signed in · Session saved" }
                                        googleAccount.isWebSessionSignedIn ->
                                            "Signed in · Session saved"
                                        else ->
                                            stringResource(R.string.google_account_sync_subtitle)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 11.sp
                                )
                            }

                            if (googleAccount.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp,
                                    color = palette.accent
                                )
                            } else if (hasActiveGoogle) {
                                TextButton(
                                    onClick = onGoogleSignOut,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("menu_google_signout_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.sign_out_label),
                                        color = palette.amber,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                }
                            } else {
                                Button(
                                    onClick = {
                                        onDismiss()
                                        onGoogleSignIn()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.accent,
                                        contentColor = Color(0xFF050811)
                                    ),
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("menu_google_signin_button")
                                ) {
                                    Text(
                                        text = "Sign in",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Chrome-style quick Google account actions
                        if (hasActiveGoogle) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    GoogleActionChip(
                                        label = "Manage Account",
                                        onClick = {
                                            onDismiss()
                                            onOpenUrl(GOOGLE_MANAGE_ACCOUNT_URL)
                                        }
                                    )
                                }
                                item {
                                    GoogleActionChip(
                                        label = "Add / Switch",
                                        onClick = {
                                            onDismiss()
                                            onOpenUrl(GOOGLE_ADD_ACCOUNT_URL)
                                        }
                                    )
                                }
                                item {
                                    GoogleActionChip(
                                        label = "Passwords",
                                        onClick = {
                                            onDismiss()
                                            onOpenUrl(GOOGLE_PASSWORDS_URL)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "menu_row_1") {
                val proxySubtitle = when (proxyState.status) {
                    ProxyStatus.CONNECTED -> {
                        val badge = proxyState.exitCountryCode.ifBlank { proxyState.selectedRegion.label }
                        "$badge · ${proxyState.latencyMs}ms"
                    }
                    ProxyStatus.CONNECTING -> "Verifying…"
                    ProxyStatus.ERROR -> "Retry"
                    ProxyStatus.OFF -> "Off · Tap"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MenuTileButton(
                        title = "Proxy / VPN",
                        subtitle = proxySubtitle,
                        icon = Icons.Filled.VpnKey,
                        active = proxyState.status == ProxyStatus.CONNECTED || proxyState.status == ProxyStatus.CONNECTING,
                        onClick = { onToggleProxy(proxyState.selectedRegion) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_proxy_toggle_tile")
                    )
                    MenuTileButton(
                        title = "Ad Blocker",
                        subtitle = if (settings.adBlockEnabled) {
                            if (blockedAdsCount > 0) "On · $blockedAdsCount blocked" else "Active"
                        } else "Off",
                        icon = Icons.Filled.Shield,
                        active = settings.adBlockEnabled,
                        onClick = onToggleAdBlock,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_adblock_toggle_tile")
                    )
                    MenuTileButton(
                        title = stringResource(R.string.auto_hide_bar_title),
                        subtitle = if (settings.autoHideBottomBar) "On" else "Off",
                        icon = Icons.Filled.ViewAgenda,
                        active = settings.autoHideBottomBar,
                        onClick = onToggleAutoHideBar,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_autohide_toggle_tile")
                    )
                }
            }

            item(key = "menu_row_2") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MenuTileButton(
                        title = "Desktop Site",
                        subtitle = if (isDesktopSite) "Active" else "Off",
                        icon = Icons.Filled.Computer,
                        active = isDesktopSite,
                        onClick = onToggleDesktopSite,
                        modifier = Modifier.weight(1f)
                    )
                    MenuTileButton(
                        title = "Nature Scene",
                        subtitle = if (settings.isNightScene) "Starlit Night" else "Golden Dawn",
                        icon = Icons.Filled.WbSunny,
                        active = !settings.isNightScene,
                        onClick = onToggleDayNight,
                        modifier = Modifier.weight(1f)
                    )
                    MenuTileButton(
                        title = "Find in Page",
                        subtitle = "Search text",
                        icon = Icons.Filled.FindInPage,
                        active = false,
                        onClick = {
                            onDismiss()
                            onOpenFindInPage()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "proxy_vpn_card") {
                val isConnected = proxyState.status == ProxyStatus.CONNECTED
                val isConnecting = proxyState.status == ProxyStatus.CONNECTING
                LiquidGlassCard(
                    borderTint = if (isConnected) palette.emerald.copy(alpha = 0.65f) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("proxy_vpn_controls_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VpnKey,
                                    contentDescription = null,
                                    tint = if (isConnected) palette.emerald else palette.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.proxy_vpn_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = palette.textPrimary
                                    )
                                    Text(
                                        text = proxyState.statusMessage,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when (proxyState.status) {
                                            ProxyStatus.CONNECTED -> palette.emerald
                                            ProxyStatus.ERROR -> Color(0xFFF59E0B)
                                            ProxyStatus.CONNECTING -> palette.accent
                                            ProxyStatus.OFF -> palette.textMuted
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = palette.accent
                                )
                            } else {
                                TextButton(
                                    onClick = { onToggleProxy(proxyState.selectedRegion) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(
                                        text = if (isConnected) "Turn Off" else "Connect",
                                        color = if (isConnected) Color(0xFFFB7185) else palette.emerald,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(ProxyRegion.entries) { region ->
                                val selected = region == proxyState.selectedRegion
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (selected) palette.accent.copy(alpha = 0.22f)
                                            else palette.textPrimary.copy(alpha = 0.08f)
                                        )
                                        .border(
                                            1.dp,
                                            if (selected) palette.accent else palette.glassBorder,
                                            RoundedCornerShape(50)
                                        )
                                        .clickable {
                                            onSelectProxyRegion(region)
                                            if (isConnected) onSwitchProxyRegion(region)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = region.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) palette.accent else palette.textSecondary
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { showCustomProxyField = !showCustomProxyField },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = if (showCustomProxyField) "Hide custom proxy" else "Custom proxy",
                                    color = palette.textSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            TextButton(
                                onClick = { BrowserProxyManager.openSystemVpnSettings(context) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = "System VPN",
                                    color = palette.accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (showCustomProxyField) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = customProxyInput,
                                    onValueChange = { customProxyInput = it },
                                    singleLine = true,
                                    placeholder = { Text("host:port or socks5://…", fontSize = 12.sp) },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("custom_proxy_input")
                                )
                                Button(
                                    onClick = {
                                        if (customProxyInput.isNotBlank()) {
                                            onConnectCustomProxy(customProxyInput)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.emerald,
                                        contentColor = Color(0xFF050811)
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("connect_custom_proxy_button")
                                ) {
                                    Text("Use", fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Text(
                            text = stringResource(R.string.proxy_vpn_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted,
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp
                        )
                    }
                }
            }

            item(key = "namaz_city_card") {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    tint = palette.emerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Namaz City & Alerts",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.textPrimary
                                )
                            }
                            TextButton(onClick = onToggleNamazNotifs) {
                                Text(
                                    text = if (settings.namazNotificationsEnabled) "Alerts ON" else "Alerts OFF",
                                    color = if (settings.namazNotificationsEnabled) palette.emerald else palette.textMuted
                                )
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(
                                items = NamazTimeCalculator.supportedCities,
                                key = { _, city -> city.name }
                            ) { idx, city ->
                                val selected = idx == settings.selectedCityIndex
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (selected) palette.emerald.copy(alpha = 0.25f)
                                            else palette.textPrimary.copy(alpha = 0.08f)
                                        )
                                        .border(
                                            1.dp,
                                            if (selected) palette.emerald else palette.glassBorder,
                                            RoundedCornerShape(50)
                                        )
                                        .clickable { onSelectCity(idx) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = city.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) palette.emerald else palette.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "bookmarks_card") {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Filled.Bookmark, contentDescription = null, tint = palette.amber, modifier = Modifier.size(16.dp))
                                Text("Bookmarks", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                            }
                            Text("${bookmarks.size} saved", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                        }

                        bookmarks.forEach { b ->
                            key(b.id) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            onDismiss()
                                            onOpenUrl(b.url)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = b.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onDeleteBookmark(b.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Remove Bookmark", tint = palette.textMuted, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "history_card") {
                LiquidGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("open_history_layer_card")
                        .clickable {
                            onDismiss()
                            onOpenHistoryLayer()
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.History,
                                    contentDescription = "History",
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "History",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = if (historyCount == 0) "No browsing history yet"
                                    else "$historyCount visited pages · View all",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textMuted
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Open History",
                            tint = palette.textSecondary
                        )
                    }
                }
            }

            item(key = "app_updates_card") {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clickable { onCheckForUpdates() },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "App Updates",
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.textPrimary
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = palette.emerald
                            )
                        }
                        if (availableUpdate != null) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onOpenUpdateRelease(availableUpdate)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.emerald,
                                    contentColor = Color(0xFF050811)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("install_available_update_button")
                            ) {
                                Text(
                                    text = "Update Ready: DewLeaf v${availableUpdate.versionName} — Download",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Button(
                            onClick = { onCheckForUpdates() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.emerald,
                                contentColor = Color(0xFF050811)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("check_app_updates_button")
                        ) {
                            if (isCheckingUpdate) {
                                CircularProgressIndicator(
                                    color = Color(0xFF050811),
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = if (isCheckingUpdate) "Checking for updates…" else "Check for Updates",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (!updateCheckStatus.isNullOrBlank()) {
                            val statusColor = when {
                                updateCheckStatus.contains("notification sent", ignoreCase = true) ||
                                    updateCheckStatus.contains("Update ready", ignoreCase = true) -> palette.emerald
                                updateCheckStatus.contains("failed", ignoreCase = true) ||
                                    updateCheckStatus.contains("allow notifications", ignoreCase = true) -> Color(0xFFF59E0B)
                                else -> palette.textSecondary
                            }
                            Text(
                                text = updateCheckStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColor,
                                modifier = Modifier.testTag("update_check_status_text")
                            )
                        }
                        if (!notificationsAllowed) {
                            TextButton(
                                onClick = { AppUpdateManager.openNotificationSettings(context) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = "Notifications are blocked — Enable in Android Settings",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFF59E0B)
                                )
                            }
                        }
                    }
                }
            }

            // Developer contact option at the very bottom of Settings
            item(key = "developer_card") {
                val devUrl = "https://wa.me/Visionary_0"
                LiquidGlassCard(
                    borderTint = palette.emerald.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("developer_whatsapp_card")
                        .clickable {
                            onDismiss()
                            val launched = runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(devUrl)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                                true
                            }.getOrDefault(false)
                            if (!launched) {
                                onOpenUrl(devUrl)
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(palette.emerald.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Code,
                                    contentDescription = "Developer",
                                    tint = palette.emerald,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = "Developer",
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.textPrimary
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open Developer WhatsApp",
                            tint = palette.emerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryLayerScreen(
    history: List<HistoryEntity>,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNoorGlassPalette.current
    var searchQuery by remember { mutableStateOf("") }
    val timeFormatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val dateHeaderFormatter = remember { SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()) }

    val filteredHistory = remember(history, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) history
        else history.filter {
            it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
        }
    }

    val groupedByDay = remember(filteredHistory) {
        val todayCal = Calendar.getInstance()
        val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val itemCal = Calendar.getInstance()

        filteredHistory.groupBy { item ->
            itemCal.timeInMillis = item.visitedAt
            when {
                itemCal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) &&
                    itemCal.get(Calendar.DAY_OF_YEAR) == todayCal.get(Calendar.DAY_OF_YEAR) -> "Today"
                itemCal.get(Calendar.YEAR) == yesterdayCal.get(Calendar.YEAR) &&
                    itemCal.get(Calendar.DAY_OF_YEAR) == yesterdayCal.get(Calendar.DAY_OF_YEAR) -> "Yesterday"
                else -> dateHeaderFormatter.format(Date(item.visitedAt))
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.baseBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Chrome-style History Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("history_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = palette.textPrimary
                        )
                    }
                    Column {
                        Text(
                            text = "History",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "${history.size} items",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textMuted
                        )
                    }
                }

                if (history.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.testTag("history_clear_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = null,
                            tint = Color(0xFFFB7185),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Clear All",
                            color = Color(0xFFFB7185),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "Search History",
                        tint = palette.textMuted
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Clear Search",
                                tint = palette.textMuted
                            )
                        }
                    }
                },
                placeholder = { Text("Search history…", fontSize = 13.sp) },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
                    .testTag("history_search_input")
            )

            if (filteredHistory.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = if (history.isEmpty()) "No browsing history yet" else "No matching pages found",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary
                        )
                        Text(
                            text = if (history.isEmpty()) "Pages you visit in standard tabs will appear here chronologically."
                            else "Try searching with a different keyword or domain.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groupedByDay.forEach { (dayLabel, entries) ->
                        item(key = "header_$dayLabel") {
                            Text(
                                text = dayLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
                            )
                        }
                        items(entries, key = { it.id }) { entry ->
                            LiquidGlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onBack()
                                        onOpenUrl(entry.url)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(palette.accent.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Public,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.title.ifBlank { entry.url },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = entry.url,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = timeFormatter.format(Date(entry.visitedAt)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textSecondary
                                    )
                                    IconButton(
                                        onClick = { onDeleteItem(entry.id) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Remove History Entry",
                                            tint = palette.textMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuTileButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNoorGlassPalette.current
    LiquidGlassCard(
        borderTint = if (active) palette.accent else null,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (active) palette.accent else palette.textSecondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) palette.accent else palette.textMuted,
                maxLines = 1
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

@Composable
private fun GoogleActionChip(
    label: String,
    onClick: () -> Unit
) {
    val palette = LocalNoorGlassPalette.current
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(palette.textPrimary.copy(alpha = 0.08f))
            .border(1.dp, palette.glassBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary
        )
    }
}

private fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "0.0 MB/s"
    val mbPerSec = bytesPerSec / (1024.0 * 1024.0)
    return if (mbPerSec >= 0.1) {
        String.format(Locale.US, "%.1f MB/s", mbPerSec)
    } else {
        String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
    }
}
