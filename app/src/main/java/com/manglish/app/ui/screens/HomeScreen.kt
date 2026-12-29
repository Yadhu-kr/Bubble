package com.manglish.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manglish.app.data.preferences.Provider
import com.manglish.app.data.preferences.UserPreferences
import com.manglish.app.system.accessibility.ChatScreenClassifier
import com.manglish.app.system.accessibility.ChatScreenContext
import com.manglish.app.ui.components.DotMatrixBubbleCanvas
import com.manglish.app.ui.components.DottedLeaderRow
import com.manglish.app.ui.components.MatrixActionButton
import com.manglish.app.ui.components.ReticleViewport
import com.manglish.app.ui.components.SegmentedMeterBar
import com.manglish.app.ui.theme.TuiTheme

@Composable
fun HomeScreen(
    prefs: UserPreferences,
    hasOverlay: Boolean,
    isA11yEnabled: Boolean,
    isA11yLive: Boolean,
    isServiceRunning: Boolean,
    chatCtx: ChatScreenContext,
    onToggleService: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenA11ySettings: () -> Unit,
    onOpenAiEngine: () -> Unit,
    onOpenApps: () -> Unit
) {
    val p = TuiTheme.palette
    val totalApps = ChatScreenClassifier.APP_DISPLAY_NAMES.size
    val activeAppsCount = prefs.enabledChatApps.count { it in ChatScreenClassifier.APP_DISPLAY_NAMES }

    val readinessScore = listOf(
        hasOverlay,
        isA11yLive,
        isServiceRunning
    ).count { it } / 3f

    val engineName = when {
        !prefs.isAiFallbackEnabled -> "OFFLINE"
        prefs.selectedProvider == Provider.GROQ -> "GROQ"
        else -> "GEMINI"
    }
    val hasActiveKey = when {
        !prefs.isAiFallbackEnabled -> true
        prefs.selectedProvider == Provider.GROQ -> prefs.groqApiKey.isNotBlank()
        else -> prefs.customApiKey.isNotBlank()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "hero") {
            val statusCaption = when {
                !hasOverlay -> "STATUS: OVERLAY REQUIRED"
                !isA11yLive && isA11yEnabled -> "STATUS: RE-TOGGLE ACCESSIBILITY"
                !isA11yLive -> "STATUS: ACCESSIBILITY OFF"
                isServiceRunning && chatCtx.isInActiveChat -> "ACTIVE: ${chatCtx.appName.uppercase()}"
                isServiceRunning -> "STATUS: WATCHING CHATS"
                else -> "STATUS: STANDBY"
            }

            ReticleViewport(
                modifier = Modifier.height(276.dp),
                showCornerGlyphs = true,
                showMiniWave = isServiceRunning,
                captionLines = listOf(
                    "MANGLISH <> ENGLISH",
                    statusCaption
                ),
                onClick = {
                    if (!hasOverlay) onOpenOverlaySettings()
                    else if (!isA11yLive) onOpenA11ySettings()
                    else onToggleService()
                }
            ) {
                DotMatrixBubbleCanvas(
                    isActive = isServiceRunning && isA11yLive,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(bottom = 36.dp)
                        .size(152.dp)
                )
            }
        }

        item(key = "readout") {
            Column(modifier = Modifier.fillMaxWidth()) {
                DottedLeaderRow(
                    label = "SERVICE",
                    value = if (isServiceRunning) "ACTIVE" else "OFF",
                    valueColor = if (isServiceRunning) p.ok else p.inkMuted,
                    onClick = onToggleService
                )
                DottedLeaderRow(
                    label = "OVERLAY",
                    value = if (hasOverlay) "GRANTED" else "ENABLE",
                    valueColor = if (hasOverlay) p.ok else p.err,
                    showChevron = !hasOverlay,
                    onClick = if (!hasOverlay) onOpenOverlaySettings else null
                )
                DottedLeaderRow(
                    label = "ACCESSIBILITY",
                    value = when {
                        isA11yLive -> "LIVE"
                        isA11yEnabled -> "RE-ENABLE"
                        else -> "ENABLE"
                    },
                    valueColor = when {
                        isA11yLive -> p.ok
                        isA11yEnabled -> p.warn
                        else -> p.err
                    },
                    showChevron = !isA11yLive,
                    onClick = if (!isA11yLive) onOpenA11ySettings else null
                )
                DottedLeaderRow(
                    label = "ENGINE",
                    value = if (hasActiveKey) engineName else "$engineName (NO KEY)",
                    valueColor = if (hasActiveKey) p.ink else p.warn,
                    showChevron = true,
                    onClick = onOpenAiEngine
                )
                DottedLeaderRow(
                    label = "CHAT APPS",
                    value = "$activeAppsCount OF $totalApps",
                    showChevron = true,
                    onClick = onOpenApps
                )
            }
        }

        item(key = "meter") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SegmentedMeterBar(
                    fraction = readinessScore,
                    cellCount = 26,
                    heightDp = 16.dp,
                    activeColor = if (readinessScore >= 1f) p.ok else p.ink
                )

                val ctaLabel = when {
                    !hasOverlay -> "GRANT OVERLAY PERMISSION"
                    !isA11yLive && isA11yEnabled -> "RE-ENABLE ACCESSIBILITY"
                    !isA11yLive -> "ENABLE ACCESSIBILITY"
                    isServiceRunning -> "STOP BUBBLE"
                    else -> "START BUBBLE"
                }

                MatrixActionButton(
                    label = ctaLabel,
                    primary = !isServiceRunning || !hasOverlay || !isA11yLive,
                    danger = isServiceRunning && hasOverlay && isA11yLive,
                    onClick = {
                        when {
                            !hasOverlay -> onOpenOverlaySettings()
                            !isA11yLive -> onOpenA11ySettings()
                            else -> onToggleService()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Tap the floating dot inside a chat to convert typed text in-place. Hold it to read the full conversation.",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = p.inkMuted
                )
            }
        }
    }
}
