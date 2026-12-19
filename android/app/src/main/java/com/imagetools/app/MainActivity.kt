package com.imagetools.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class TabDef(val key: String, val label: String, val icon: BubbleKind)

private val TABS = listOf(
    TabDef("extract", "Extract", BubbleKind.Extract),
    TabDef("generate", "Generate", BubbleKind.Generate),
    TabDef("video", "Video", BubbleKind.Video),
    TabDef("tts", "Speech out", BubbleKind.Tts),
    TabDef("stt", "Speech in", BubbleKind.Stt),
    TabDef("vision", "Vision", BubbleKind.Vision),
    TabDef("chat", "Chat", BubbleKind.Chat),
    TabDef("tools", "Tools", BubbleKind.Tools),
    TabDef("jev", "Ask Jev", BubbleKind.Jev),
    TabDef("settings", "Settings", BubbleKind.Settings),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LogStore.init(this)
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            LogStore.logNow(
                "CRASH on ${thread.name}: ${describeError(error)}\n${error.stackTraceToString().take(2500)}",
                "ERROR",
            )
            previousHandler?.uncaughtException(thread, error)
        }
        val prefs = Prefs(this)
        LogStore.log(
            "Image Tools ${APP_VERSION} started (Android ${android.os.Build.VERSION.RELEASE}, API ${android.os.Build.VERSION.SDK_INT})"
        )
        setContent {
            ImageToolsTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Palette.Background) {
                    AppShell(prefs)
                }
            }
        }
    }
}

@Composable
private fun AppShell(prefs: Prefs) {
    var tab by remember { mutableStateOf("extract") }

    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Background)
            // Keep the header clear of the status bar / gesture bar, and lift
            // content above the keyboard (targetSdk 35 is edge-to-edge).
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Brand header
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BubbleIcon(BubbleKind.Extract, size = 40.dp, active = true)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Image Tools", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Palette.TextPrimary)
                Text("Text in. Images out.", fontSize = 12.sp, color = Palette.TextMuted)
            }
        }

        // Section chips with bubbly icons
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TABS.forEach { def ->
                val active = tab == def.key
                Row(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) Palette.SurfaceRaised else Palette.Background)
                        .border(
                            1.dp,
                            if (active) Palette.TextPrimary.copy(alpha = 0.55f) else Palette.Border,
                            RoundedCornerShape(999.dp)
                        )
                        .clickable { tab = def.key }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BubbleIcon(def.icon, size = 30.dp, active = active)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        def.label,
                        color = if (active) Palette.TextPrimary else Palette.TextSecondary,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp,
                    )
                }
            }
        }

        Box(Modifier.weight(1f)) {
            when (tab) {
                "extract" -> ExtractScreen(prefs)
                "generate" -> GenerateScreen(prefs)
                "video" -> VideoScreen(prefs)
                "tts" -> TtsScreen(prefs)
                "stt" -> SttScreen(prefs)
                "vision" -> VisionScreen(prefs)
                "chat" -> ChatScreen(prefs)
                "tools" -> ToolsScreen(prefs)
                "jev" -> JevScreen(prefs)
                else -> SettingsScreen(prefs)
            }
        }

        // Persistent error banner: failures surface here whichever tab is open
        // and wherever the user has scrolled, not only in the Settings logs.
        LogStore.lastError?.let { error ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Palette.Surface)
                    .border(1.dp, Palette.Danger.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Last error", color = Palette.Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(
                        error.lineSequence().take(5).joinToString("\n"),
                        color = Palette.TextPrimary,
                        fontSize = 12.sp,
                    )
                }
                Text(
                    "Dismiss",
                    color = Palette.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { LogStore.clearError() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }

        // Thin teal-to-blue gradient strip along the bottom edge
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(Brush.horizontalGradient(listOf(Palette.Accent, Palette.AccentDeepBlue())))
        )
    }
}

private fun Palette.AccentDeepBlue() = androidx.compose.ui.graphics.Color(0xFF0E76FF)
