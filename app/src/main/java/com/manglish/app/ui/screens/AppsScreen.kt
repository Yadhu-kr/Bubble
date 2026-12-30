package com.manglish.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manglish.app.data.preferences.UserPreferences
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.system.accessibility.ChatScreenClassifier
import com.manglish.app.ui.components.DottedLeaderRow
import com.manglish.app.ui.components.DottedLeaderToggleRow
import com.manglish.app.ui.components.MatrixSectionLabel
import com.manglish.app.ui.components.SegmentedMeterBar
import com.manglish.app.ui.theme.TuiTheme
import kotlinx.coroutines.launch

private data class AppScopeItem(
    val key: String,
    val label: String,
    val subtitle: String
)

private val APP_SCOPE_ITEMS = listOf(
    AppScopeItem("whatsapp", "WHATSAPP", "Individual and group chats only"),
    AppScopeItem("instagram", "INSTAGRAM", "Direct messages only (blocks Reels and feed)"),
    AppScopeItem("telegram", "TELEGRAM", "Active chat conversations"),
    AppScopeItem("messenger", "MESSENGER", "Active chat threads"),
    AppScopeItem("signal", "SIGNAL", "Active encrypted chats"),
    AppScopeItem("messages", "MESSAGES", "SMS and RCS threads")
)

@Composable
fun AppsScreen(
    prefs: UserPreferences,
    preferencesRepository: UserPreferencesRepository
) {
    val p = TuiTheme.palette
    val scope = rememberCoroutineScope()
    val enabledCount = prefs.enabledChatApps.count { it in ChatScreenClassifier.APP_DISPLAY_NAMES }
    val totalCount = APP_SCOPE_ITEMS.size

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "intro") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Bubble appears only inside open chat threads — never on WhatsApp home, Instagram Reels, or feeds.",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = p.inkMuted
                )
                SegmentedMeterBar(
                    fraction = enabledCount.toFloat() / totalCount.coerceAtLeast(1),
                    cellCount = 24,
                    heightDp = 14.dp,
                    activeColor = p.ink
                )
            }
        }

        item(key = "visibility") {
            Column {
                MatrixSectionLabel(text = "VISIBILITY")
                DottedLeaderToggleRow(
                    label = "CHAT-ONLY MODE",
                    subtitle = "Hide outside active conversations",
                    checked = prefs.chatOnlyMode,
                    onCheckedChange = { scope.launch { preferencesRepository.setChatOnlyMode(it) } }
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
            }
        }

        item(key = "apps_list") {
            Column {
                MatrixSectionLabel(
                    text = "SUPPORTED APPS",
                    trailing = "$enabledCount / $totalCount"
                )
                APP_SCOPE_ITEMS.forEach { item ->
                    DottedLeaderToggleRow(
                        label = item.label,
                        subtitle = item.subtitle,
                        checked = prefs.enabledChatApps.contains(item.key),
                        onCheckedChange = { enable ->
                            val next = prefs.enabledChatApps.toMutableSet()
                            if (enable) next.add(item.key) else next.remove(item.key)
                            scope.launch { preferencesRepository.setEnabledChatApps(next) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = p.border)
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        if (prefs.mutedChats.isNotEmpty()) {
            item(key = "muted_chats") {
                val sortedMuted = prefs.mutedChats.sorted()
                Column {
                    MatrixSectionLabel(
                        text = "MUTED CHATS",
                        trailing = "CLEAR ALL",
                        onTrailingClick = {
                            scope.launch { preferencesRepository.clearMutedChats() }
                        }
                    )
                    sortedMuted.forEach { muteKey ->
                        val appKey = muteKey.substringBefore("|", "")
                        val chatTitle = muteKey.substringAfter("|", muteKey)
                        val appLabel = ChatScreenClassifier.APP_DISPLAY_NAMES[appKey] ?: appKey.uppercase()
                        DottedLeaderRow(
                            label = chatTitle,
                            value = "UNMUTE",
                            valueColor = p.warn,
                            subtitle = appLabel,
                            onClick = {
                                scope.launch { preferencesRepository.unmuteChat(muteKey) }
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = p.border)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}
