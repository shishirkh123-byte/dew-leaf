package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.namaz.NamazScheduleState
import com.example.ui.quotes.PeacefulQuote
import com.example.ui.theme.LocalNoorGlassPalette

@Composable
fun HomeOverlayScreen(
    namazSchedule: NamazScheduleState,
    quote: PeacefulQuote,
    quoteRotationCount: Int,
    onTestNamazAlert: () -> Unit,
    onCycleQuote: () -> Unit,
    onFocusUrlBar: () -> Unit,
    onNavigateUrl: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNoorGlassPalette.current
    val refreshRotation by animateFloatAsState(
        targetValue = quoteRotationCount * 180f,
        label = "quoteRotate"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Live Namaz Waqt Countdown Card
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("namaz_schedule_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.emerald.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = "Namaz Schedule",
                                    tint = palette.emerald,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "${stringResource(R.string.next_namaz_label).uppercase()} • ${namazSchedule.city.name.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.emerald
                                )
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${namazSchedule.nextWaqt.name} at ${namazSchedule.nextWaqt.displayTime}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = palette.textPrimary
                                    )
                                    Text(
                                        text = "(${namazSchedule.remainingLabel})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = palette.amber,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = onTestNamazAlert,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.emerald,
                                contentColor = Color(0xFF051310)
                            ),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("test_namaz_alert_button")
                        ) {
                            Text(
                                text = stringResource(R.string.test_alert_button),
                                style = MaterialTheme.typography.labelLarge,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        namazSchedule.waqtList.forEach { waqt ->
                            val isNext = waqt.name == namazSchedule.nextWaqt.name
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isNext) palette.emerald.copy(alpha = 0.28f)
                                        else Color(0x33040A12)
                                    )
                                    .then(
                                        if (isNext) {
                                            Modifier.border(
                                                1.dp,
                                                palette.emerald.copy(alpha = 0.45f),
                                                RoundedCornerShape(14.dp)
                                            )
                                        } else Modifier
                                    )
                                    .padding(vertical = 7.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    text = waqt.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isNext) palette.emerald else palette.textSecondary,
                                    maxLines = 1
                                )
                                Text(
                                    text = waqt.compactTime,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isNext) palette.textPrimary else palette.textMuted,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // 2. Uplifting Daily Quote Card
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("daily_quote_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "✦ ${stringResource(R.string.daily_reflection_label).uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent
                        )
                        Text(
                            text = quote.text,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Text(
                            text = quote.attribution,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted
                        )
                    }

                    IconButton(
                        onClick = onCycleQuote,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.textPrimary.copy(alpha = 0.09f))
                            .testTag("refresh_quote_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh Uplifting Quote",
                            tint = palette.textSecondary,
                            modifier = Modifier
                                .size(19.dp)
                                .graphicsLayer { rotationZ = refreshRotation }
                        )
                    }
                }
            }

            // 3. Clean Quick Access Shortcuts (with direct open-source / app download portals)
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_access_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.quick_access_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.textSecondary
                        )
                        Text(
                            text = stringResource(R.string.zero_lag_engine),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textMuted
                        )
                    }

                    val openGitHub = androidx.compose.runtime.remember(onNavigateUrl) {
                        { onNavigateUrl("https://github.com/trending") }
                    }
                    val openFDroid = androidx.compose.runtime.remember(onNavigateUrl) {
                        { onNavigateUrl("https://f-droid.org") }
                    }
                    val openQuran = androidx.compose.runtime.remember(onNavigateUrl) {
                        { onNavigateUrl("https://quran.com") }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickShortcutItem(
                            label = "Search",
                            icon = Icons.Filled.Search,
                            tint = palette.accent,
                            onClick = onFocusUrlBar,
                            testTag = "shortcut_search",
                            modifier = Modifier.weight(1f)
                        )
                        QuickShortcutItem(
                            label = "GitHub",
                            icon = Icons.Filled.Code,
                            tint = palette.textPrimary,
                            onClick = openGitHub,
                            testTag = "shortcut_github",
                            modifier = Modifier.weight(1f)
                        )
                        QuickShortcutItem(
                            label = "F-Droid",
                            icon = Icons.Filled.Shield,
                            tint = palette.amber,
                            onClick = openFDroid,
                            testTag = "shortcut_fdroid",
                            modifier = Modifier.weight(1f)
                        )
                        QuickShortcutItem(
                            label = "Quran",
                            icon = Icons.Filled.MenuBook,
                            tint = palette.emerald,
                            onClick = openQuran,
                            testTag = "shortcut_quran",
                            modifier = Modifier.weight(1f)
                        )
                        QuickShortcutItem(
                            label = "Downloads",
                            icon = Icons.Filled.Download,
                            tint = palette.emerald,
                            onClick = onOpenDownloads,
                            testTag = "shortcut_downloads",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

private val QuickShortcutShape = RoundedCornerShape(16.dp)

@Composable
private fun QuickShortcutItem(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalNoorGlassPalette.current
    SpringGlassBox(
        onClick = onClick,
        shape = QuickShortcutShape,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(QuickShortcutShape)
                    .background(tint.copy(alpha = 0.16f))
                    .border(1.dp, tint.copy(alpha = 0.28f), QuickShortcutShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
