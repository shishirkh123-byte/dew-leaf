package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LocalNoorGlassPalette

@Composable
fun FloatingDockRestoreButton(
    tabCount: Int,
    hasActiveDownloads: Boolean,
    isProxyActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNoorGlassPalette.current
    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(end = 10.dp, bottom = 10.dp)
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("restore_bottom_dock_button"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(palette.glassSheet.copy(alpha = 0.88f))
                .border(
                    width = 1.dp,
                    color = when {
                        isProxyActive -> palette.emerald.copy(alpha = 0.75f)
                        hasActiveDownloads -> palette.accent.copy(alpha = 0.75f)
                        else -> palette.glassBorder
                    },
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowUp,
                contentDescription = stringResource(R.string.expand_toolbar_cd),
                tint = if (isProxyActive) palette.emerald else palette.textPrimary,
                modifier = Modifier.size(20.dp)
            )
            if (hasActiveDownloads) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                )
            }
        }
    }
}

@Composable
fun BrowserFloatingDock(
    urlText: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    isHome: Boolean,
    tabCount: Int,
    hasActiveDownloads: Boolean,
    showFindBar: Boolean,
    findQuery: String,
    showCollapseButton: Boolean = false,
    urlFocusRequester: FocusRequester,
    onUrlChange: (String) -> Unit,
    onSubmitUrl: () -> Unit,
    onReload: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenMenu: () -> Unit,
    onBookmarkClick: () -> Unit,
    onCollapseDock: () -> Unit = {},
    onFindQueryChange: (String) -> Unit,
    onFindNext: (Boolean) -> Unit,
    onCloseFindBar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNoorGlassPalette.current
    val focusManager = LocalFocusManager.current
    val compact = !isHome

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 4.dp else 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)
        ) {
            AnimatedVisibility(visible = showFindBar) {
                LiquidGlassCard(
                    strong = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BasicTextField(
                            value = findQuery,
                            onValueChange = onFindQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            ),
                            cursorBrush = SolidColor(palette.accent),
                            decorationBox = { inner ->
                                if (findQuery.isEmpty()) {
                                    Text(
                                        text = "Find in page…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textMuted,
                                        fontSize = 13.sp
                                    )
                                }
                                inner()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 6.dp)
                                .testTag("find_in_page_input")
                        )
                        IconButton(
                            onClick = { onFindNext(false) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowUp,
                                contentDescription = "Previous Match",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { onFindNext(true) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Next Match",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onCloseFindBar,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close Find Bar",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            LiquidGlassCard(
                strong = true,
                shape = RoundedCornerShape(if (compact) 22.dp else 28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 4.dp else 8.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp)
                ) {
                    // Compact URL / Search Pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(palette.textPrimary.copy(alpha = 0.08f))
                            .border(1.dp, palette.glassBorder, RoundedCornerShape(50))
                            .padding(start = if (compact) 10.dp else 14.dp, end = 2.dp, top = 0.dp, bottom = 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isHome) Icons.Filled.Lock else Icons.Filled.Shield,
                            contentDescription = "HTTPS Protection",
                            tint = if (isHome) palette.accent else palette.emerald,
                            modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                        )
                        BasicTextField(
                            value = urlText,
                            onValueChange = onUrlChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = if (compact) 12.5.sp else 13.5.sp
                            ),
                            cursorBrush = SolidColor(palette.accent),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    focusManager.clearFocus()
                                    onSubmitUrl()
                                }
                            ),
                            decorationBox = { inner ->
                                if (urlText.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.url_bar_placeholder),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textMuted,
                                        fontSize = if (compact) 12.5.sp else 13.5.sp
                                    )
                                }
                                inner()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = if (compact) 6.dp else 8.dp)
                                .focusRequester(urlFocusRequester)
                                .testTag("url_input_field")
                        )
                        if (!isHome) {
                            IconButton(
                                onClick = onBookmarkClick,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("bookmark_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BookmarkBorder,
                                    contentDescription = "Bookmark Current Page",
                                    tint = palette.amber,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                onReload()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reload_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Reload Page",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(if (compact) 16.dp else 18.dp)
                            )
                        }
                    }

                    // Bottom Browser Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val iconSize = if (compact) 19.dp else 22.dp
                        IconButton(
                            onClick = onBack,
                            enabled = canGoBack || !isHome,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("nav_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = if (canGoBack || !isHome) palette.textPrimary else palette.textMuted.copy(alpha = 0.4f),
                                modifier = Modifier.size(iconSize)
                            )
                        }

                        IconButton(
                            onClick = onForward,
                            enabled = canGoForward,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("nav_forward_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Forward",
                                tint = if (canGoForward) palette.textPrimary else palette.textMuted.copy(alpha = 0.4f),
                                modifier = Modifier.size(iconSize)
                            )
                        }

                        IconButton(
                            onClick = onHome,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("nav_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Home,
                                contentDescription = "Home",
                                tint = palette.accent,
                                modifier = Modifier.size(iconSize)
                            )
                        }

                        Box(contentAlignment = Alignment.TopEnd) {
                            IconButton(
                                onClick = onOpenDownloads,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("nav_downloads_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Downloads",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(iconSize)
                                )
                            }
                            if (hasActiveDownloads) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 10.dp, end = 10.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(palette.accent)
                                )
                            }
                        }

                        IconButton(
                            onClick = onOpenTabs,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("nav_tabs_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (compact) 21.dp else 24.dp)
                                    .border(1.8.dp, palette.textPrimary, RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tabCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = if (compact) 10.sp else 11.sp,
                                    color = palette.textPrimary
                                )
                            }
                        }

                        if (showCollapseButton && compact) {
                            IconButton(
                                onClick = onCollapseDock,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("collapse_dock_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.collapse_toolbar_cd),
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(iconSize)
                                )
                            }
                        }

                        IconButton(
                            onClick = onOpenMenu,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("nav_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "Browser Menu",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(iconSize)
                            )
                        }
                    }
                }
            }
        }
    }
}
