package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.BookmarkEntity
import com.example.data.local.BrowserSettings
import com.example.data.local.HistoryEntity
import com.example.download.ActiveDownloadItem
import com.example.download.DownloadStatus
import com.example.namaz.NamazTimeCalculator
import com.example.ui.BrowserTab
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalNoorGlassPalette
import com.example.update.AppUpdateManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsBottomSheet(
    downloads: List<ActiveDownloadItem>,
    onStartDirectDownload: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRemove: (String) -> Unit,
    onOpenFile: (ActiveDownloadItem) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNoorGlassPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var directUrl by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.glassSheet,
        contentColor = palette.textPrimary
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
                                    if (item.status == DownloadStatus.COMPLETED) {
                                        Brush.horizontalGradient(listOf(palette.emerald, palette.emerald))
                                    } else {
                                        Brush.horizontalGradient(listOf(palette.accent, Color(0xFF818CF8)))
                                    }
                                )
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabsBottomSheet(
    tabs: List<BrowserTab>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNoorGlassPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.glassSheet,
        contentColor = palette.textPrimary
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onNewTab(true) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFA855F7).copy(alpha = 0.22f),
                            contentColor = Color(0xFFE9D5FF)
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("new_private_tab_button")
                    ) {
                        Icon(Icons.Filled.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Private", fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
                    }
                    Button(
                        onClick = { onNewTab(false) },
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
                        Text("New Tab", fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val isCurrent = tab.id == activeTabId
                    LiquidGlassCard(
                        borderTint = if (isCurrent) palette.accent else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectTab(tab.id) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (tab.isIncognito) "🕵️ ${tab.title}" else tab.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onCloseTab(tab.id) },
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(palette.textMuted.copy(alpha = 0.16f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Close Tab",
                                        tint = palette.textPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Text(
                                text = tab.url.ifBlank { "Animated Nature Home" },
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMenuSheet(
    settings: BrowserSettings,
    isIncognito: Boolean,
    isDesktopSite: Boolean,
    isCheckingUpdate: Boolean,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    onToggleIncognito: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onToggleDayNight: () -> Unit,
    onToggleAiShield: () -> Unit,
    onToggleAdBlock: () -> Unit,
    onToggleNamazNotifs: () -> Unit,
    onOpenFindInPage: () -> Unit,
    onSelectCity: (Int) -> Unit,
    onOpenUrl: (String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onClearHistory: () -> Unit,
    onCheckForUpdates: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNoorGlassPalette.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val timeFormatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    var feedUrlInput by remember(settings.updateFeedUrl) {
        mutableStateOf(AppUpdateManager.effectiveFeedUrl(context, settings.updateFeedUrl))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.glassSheet,
        contentColor = palette.textPrimary
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.browser_controls_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MenuTileButton(
                        title = "Private Tab",
                        subtitle = if (isIncognito) "Active" else "Off",
                        icon = Icons.Filled.VisibilityOff,
                        active = isIncognito,
                        onClick = onToggleIncognito,
                        modifier = Modifier.weight(1f)
                    )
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
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MenuTileButton(
                        title = "AI Shield",
                        subtitle = if (settings.aiShieldEnabled) "Active" else "Paused",
                        icon = Icons.Filled.Shield,
                        active = settings.aiShieldEnabled,
                        onClick = onToggleAiShield,
                        modifier = Modifier.weight(1f)
                    )
                    MenuTileButton(
                        title = "Ad Blocker",
                        subtitle = if (settings.adBlockEnabled) "Zero-Lag On" else "Off",
                        icon = Icons.Filled.Public,
                        active = settings.adBlockEnabled,
                        onClick = onToggleAdBlock,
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

            item {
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
                            itemsIndexed(NamazTimeCalculator.supportedCities) { idx, city ->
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

            item {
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

            item {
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
                                Icon(Icons.Filled.History, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                Text("Recent History", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                            }
                            TextButton(onClick = onClearHistory) {
                                Text("Clear", color = Color(0xFFFB7185))
                            }
                        }

                        if (history.isEmpty()) {
                            Text(
                                text = "No history recorded",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textMuted,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        } else {
                            history.take(6).forEach { h ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            onDismiss()
                                            onOpenUrl(h.url)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = h.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = timeFormatter.format(Date(h.visitedAt)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textMuted,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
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
                        OutlinedTextField(
                            value = feedUrlInput,
                            onValueChange = { feedUrlInput = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "https://raw.githubusercontent.com/.../update.json",
                                    fontSize = 11.sp
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_feed_url_input")
                        )
                        Button(
                            onClick = { onCheckForUpdates(feedUrlInput) },
                            enabled = !isCheckingUpdate,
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
                            Text(
                                text = if (isCheckingUpdate) "Checking for updates…" else "Save & Check for Updates",
                                fontWeight = FontWeight.Bold
                            )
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

private fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "0.0 MB/s"
    val mbPerSec = bytesPerSec / (1024.0 * 1024.0)
    return if (mbPerSec >= 0.1) {
        String.format(Locale.US, "%.1f MB/s", mbPerSec)
    } else {
        String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
    }
}
