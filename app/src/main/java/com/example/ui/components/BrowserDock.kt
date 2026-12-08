package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
fun BrowserFloatingDock(
    urlText: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    isHome: Boolean,
    tabCount: Int,
    hasActiveDownloads: Boolean,
    showFindBar: Boolean,
    findQuery: String,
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
    onFindQueryChange: (String) -> Unit,
    onFindNext: (Boolean) -> Unit,
    onCloseFindBar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNoorGlassPalette.current
    val focusManager = LocalFocusManager.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 10.dp, vertical = if (isHome) 10.dp else 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(visible = showFindBar) {
                LiquidGlassCard(
                    strong = true,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BasicTextField(
                            value = findQuery,
                            onValueChange = onFindQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold
                            ),
                            cursorBrush = SolidColor(palette.accent),
                            decorationBox = { inner ->
                                if (findQuery.isEmpty()) {
                                    Text(
                                        text = "Find in page…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textMuted
                                    )
                                }
                                inner()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp)
                                .testTag("find_in_page_input")
                        )
                        IconButton(
                            onClick = { onFindNext(false) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowUp,
                                contentDescription = "Previous Match",
                                tint = palette.textPrimary
                            )
                        }
                        IconButton(
                            onClick = { onFindNext(true) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Next Match",
                                tint = palette.textPrimary
                            )
                        }
                        IconButton(
                            onClick = onCloseFindBar,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close Find Bar",
                                tint = palette.textSecondary
                            )
                        }
                    }
                }
            }

            LiquidGlassCard(
                strong = true,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Glowing URL / Search Pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(palette.textPrimary.copy(alpha = 0.08f))
                            .border(1.dp, palette.glassBorder, RoundedCornerShape(50))
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isHome) Icons.Filled.Lock else Icons.Filled.Shield,
                            contentDescription = "HTTPS & AI Shield",
                            tint = if (isHome) palette.accent else palette.emerald,
                            modifier = Modifier.size(16.dp)
                        )
                        BasicTextField(
                            value = urlText,
                            onValueChange = onUrlChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp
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
                                        fontSize = 13.5.sp
                                    )
                                }
                                inner()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp)
                                .focusRequester(urlFocusRequester)
                                .testTag("url_input_field")
                        )
                        if (!isHome) {
                            IconButton(
                                onClick = onBookmarkClick,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(32.dp)
                                    .testTag("bookmark_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BookmarkBorder,
                                    contentDescription = "Bookmark Current Page",
                                    tint = palette.amber,
                                    modifier = Modifier.size(18.dp)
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
                                .size(34.dp)
                                .testTag("reload_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Reload Page",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Bottom Browser Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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
                                tint = if (canGoBack || !isHome) palette.textPrimary else palette.textMuted.copy(alpha = 0.4f)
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
                                tint = if (canGoForward) palette.textPrimary else palette.textMuted.copy(alpha = 0.4f)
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
                                tint = palette.accent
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
                                    tint = palette.textSecondary
                                )
                            }
                            if (hasActiveDownloads) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 10.dp, end = 10.dp)
                                        .size(8.dp)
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
                                    .size(24.dp)
                                    .border(2.dp, palette.textPrimary, RoundedCornerShape(7.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tabCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.textPrimary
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
                                tint = palette.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
