package com.manglish.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.manglish.app.data.preferences.UserPreferences
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.domain.model.TranslationDirection
import com.manglish.app.system.voice.ModelDownloadState
import com.manglish.app.system.voice.TinyAsrModelManager
import com.manglish.app.system.voice.VoiceLanguage
import com.manglish.app.ui.components.DottedLeaderRow
import com.manglish.app.ui.components.DottedLeaderToggleRow
import com.manglish.app.ui.components.MatrixActionButton
import com.manglish.app.ui.components.MatrixSectionLabel
import com.manglish.app.ui.components.MatrixSegmentedChoice
import com.manglish.app.ui.components.MatrixSubScreenHeader
import com.manglish.app.ui.components.SegmentedMeterBar
import com.manglish.app.ui.theme.TuiTheme
import kotlinx.coroutines.launch

@Composable
fun VoiceDictationScreen(
    context: Context,
    prefs: UserPreferences,
    preferencesRepository: UserPreferencesRepository,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val p = TuiTheme.palette
    val scope = rememberCoroutineScope()

    val downloadState by TinyAsrModelManager.downloadState.collectAsState()
    var refreshTick by remember { mutableIntStateOf(0) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (!granted) {
            Toast.makeText(context, "Microphone permission is needed for dictation.", Toast.LENGTH_SHORT).show()
        }
    }

    val selectedLang = VoiceLanguage.fromCode(prefs.voiceLanguage)
    val installedMb = remember(refreshTick, downloadState) {
        TinyAsrModelManager.installedSizeBytes(context) / (1024f * 1024f)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        MatrixSubScreenHeader(title = "VOICE DICTATION", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "mic_perm") {
                Column {
                    MatrixSectionLabel(text = "MICROPHONE")
                    DottedLeaderRow(
                        label = "RECORD AUDIO",
                        value = if (hasMicPermission) "GRANTED" else "GRANT",
                        valueColor = if (hasMicPermission) p.ok else p.err,
                        showChevron = !hasMicPermission,
                        onClick = if (!hasMicPermission) {
                            { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                        } else null
                    )
                    HorizontalDivider(thickness = 1.dp, color = p.border)
                    DottedLeaderRow(
                        label = "MODEL STORAGE",
                        value = if (installedMb >= 0.1f) String.format("%.1f MB", installedMb) else "0 MB",
                        valueColor = p.inkMuted
                    )
                    HorizontalDivider(thickness = 1.dp, color = p.border)
                    DottedLeaderToggleRow(
                        label = "FLOATING MIC BUTTON",
                        subtitle = "Show quick mic below the floating bubble (hold mic to switch ML/EN)",
                        checked = prefs.floatingMicButtonEnabled,
                        onCheckedChange = { scope.launch { preferencesRepository.setFloatingMicButtonEnabled(it) } }
                    )
                }
            }

            item(key = "defaults") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MatrixSectionLabel(text = "DEFAULT SPOKEN LANGUAGE")
                        MatrixSegmentedChoice(
                            options = listOf(
                                VoiceLanguage.MALAYALAM to "MALAYALAM",
                                VoiceLanguage.ENGLISH to "ENGLISH"
                            ),
                            selected = selectedLang,
                            onSelect = { lang ->
                                scope.launch { preferencesRepository.setVoiceLanguage(lang.code) }
                            }
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MatrixSectionLabel(text = "DEFAULT OUTPUT")
                        MatrixSegmentedChoice(
                            options = listOf(
                                TranslationDirection.FORCE_ENGLISH_TO_MANGLISH to "MANGLISH",
                                TranslationDirection.FORCE_MANGLISH_TO_ENGLISH to "ENGLISH"
                            ),
                            selected = prefs.voiceOutputTarget,
                            onSelect = { dir ->
                                scope.launch { preferencesRepository.setVoiceOutputTarget(dir) }
                            }
                        )
                    }
                }
            }

            item(key = "packs") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MatrixSectionLabel(text = "TINYASR ON-DEVICE MODELS")

                    VoiceLanguage.entries.forEach { lang ->
                        val isReady = remember(refreshTick, downloadState) {
                            TinyAsrModelManager.isReady(context, lang)
                        }
                        val activeDownload = (downloadState as? ModelDownloadState.Downloading)
                            ?.takeIf { it.language == lang }
                        val langError = (downloadState as? ModelDownloadState.Error)
                            ?.takeIf { it.language == lang }
                        val anyDownloading = downloadState is ModelDownloadState.Downloading

                        val sizeNote = if (lang == VoiceLanguage.MALAYALAM) {
                            "~${lang.approxSizeMb} MB (+2 MB VAD) · South Indian pack"
                        } else {
                            "~${lang.approxSizeMb} MB · English pack"
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, p.borderStrong, RoundedCornerShape(2.dp))
                                .background(p.surface, RoundedCornerShape(2.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = lang.label.uppercase(),
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = p.ink
                                    )
                                    Text(
                                        text = sizeNote,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        color = p.inkMuted
                                    )
                                }
                                Text(
                                    text = when {
                                        activeDownload != null -> "LOADING"
                                        isReady -> "READY"
                                        else -> "NOT INSTALLED"
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp,
                                    color = when {
                                        activeDownload != null -> p.warn
                                        isReady -> p.ok
                                        else -> p.inkMuted
                                    }
                                )
                            }

                            if (activeDownload != null) {
                                SegmentedMeterBar(
                                    fraction = activeDownload.progress.coerceIn(0.02f, 1f),
                                    cellCount = 22,
                                    heightDp = 10.dp,
                                    activeColor = p.ink
                                )
                                Text(
                                    text = activeDownload.statusLabel,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = p.inkMuted
                                )
                            }

                            if (langError != null) {
                                Text(
                                    text = "Error: ${langError.message}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = p.err
                                )
                            }

                            if (isReady && activeDownload == null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Stored offline on device",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = p.ok
                                    )
                                    Text(
                                        text = "DELETE",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = p.err,
                                        modifier = Modifier
                                            .clickable(enabled = !anyDownloading) {
                                                TinyAsrModelManager.deletePack(context, lang)
                                                refreshTick++
                                                Toast.makeText(
                                                    context,
                                                    "${lang.label} model removed",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    )
                                }
                            } else if (activeDownload == null) {
                                MatrixActionButton(
                                    label = "DOWNLOAD ${lang.label.uppercase()} (~${lang.approxSizeMb} MB)",
                                    primary = lang == VoiceLanguage.MALAYALAM,
                                    enabled = !anyDownloading,
                                    onClick = {
                                        scope.launch {
                                            val res = TinyAsrModelManager.downloadPack(context, lang)
                                            refreshTick++
                                            if (res.isSuccess) {
                                                Toast.makeText(
                                                    context,
                                                    "${lang.label} dictation model ready",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "Download failed: ${res.exceptionOrNull()?.message ?: "unknown"}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            item(key = "note") {
                Text(
                    text = "How it works: Telegram's TinyASR transcribes your voice 100% on-device. When online, your Gemini/Groq keys convert the transcript into clean Manglish or English (fixing phonetically transcribed English words). When offline, Bubble falls back to its built-in Malayalam transliterator and phrasebook.",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = p.inkMuted
                )
            }
        }
    }
}
