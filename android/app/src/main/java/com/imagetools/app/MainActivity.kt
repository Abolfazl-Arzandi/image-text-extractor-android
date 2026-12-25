package com.imagetools.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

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
        // Dark canvas — keep status bar & navigation bar icons crisp white.
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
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
            "Herculus ${APP_VERSION} started (Android ${android.os.Build.VERSION.RELEASE}, API ${android.os.Build.VERSION.SDK_INT})"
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

    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Background)
    ) {
        // Subtle ambient floating aurora bubbles behind the glass UI
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Palette.Accent.copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(size.width * 0.12f, size.height * 0.06f),
                    radius = size.width * 0.72f,
                ),
                radius = size.width * 0.72f,
                center = Offset(size.width * 0.12f, size.height * 0.06f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Palette.AccentCyan.copy(alpha = 0.09f), Color.Transparent),
                    center = Offset(size.width * 0.92f, size.height * 0.22f),
                    radius = size.width * 0.56f,
                ),
                radius = size.width * 0.56f,
                center = Offset(size.width * 0.92f, size.height * 0.22f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Palette.AccentViolet.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(size.width * 0.80f, size.height * 0.88f),
                    radius = size.width * 0.68f,
                ),
                radius = size.width * 0.68f,
                center = Offset(size.width * 0.80f, size.height * 0.88f),
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                // Keep header & floating dock clear of system bars and keyboard (targetSdk 35 edge-to-edge).
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Sleek Herculus brand header with version pill & quick Settings bubble
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HerculusBrandMark(size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Herculus",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp,
                            color = Palette.TextPrimary,
                        )
                        Text(
                            "v$APP_VERSION",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Palette.AccentBright,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Palette.AccentSoft)
                                .border(1.dp, Palette.Accent.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        "AI Bubble Studio · Text, Media & Chat",
                        fontSize = 12.sp,
                        color = Palette.TextMuted,
                    )
                }
                val settingsInteraction = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .bubbleScale(settingsInteraction, pressedScale = 0.90f)
                        .clickable(
                            interactionSource = settingsInteraction,
                            indication = null,
                            onClick = { tab = "settings" },
                        )
                ) {
                    BubbleIcon(BubbleKind.Settings, size = 38.dp, active = tab == "settings")
                }
            }

            // Smoothly animated active screen container
            Box(Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInVertically(tween(220)) { it / 28 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically(tween(160)) { -it / 40 })
                    },
                    label = "screenTransition",
                ) { activeTab ->
                    when (activeTab) {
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
            }

            // Floating coral error bubble toast (visible above the dock on any tab)
            LogStore.lastError?.let { error ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .shadow(12.dp, RoundedCornerShape(22.dp), spotColor = Palette.Danger.copy(alpha = 0.35f))
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xF2241219))
                        .border(1.dp, Palette.Danger.copy(alpha = 0.50f), RoundedCornerShape(22.dp))
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Palette.Danger)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Last error", color = Palette.Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(
                            error.lineSequence().take(4).joinToString("\n"),
                            color = Palette.TextPrimary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    Text(
                        "Dismiss",
                        color = Palette.Danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(start = 10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Palette.DangerSoft)
                            .clickable { LogStore.clearError() }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Thumb-friendly floating glass bubble dock
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .shadow(
                        elevation = 18.dp,
                        shape = RoundedCornerShape(30.dp),
                        ambientColor = Color.Black.copy(alpha = 0.65f),
                        spotColor = Palette.Accent.copy(alpha = 0.18f),
                    )
                    .clip(RoundedCornerShape(30.dp))
                    .background(Palette.DockBackground)
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(Palette.BorderGlossTop, Palette.BorderGlossBottom)
                        ),
                        shape = RoundedCornerShape(30.dp),
                    )
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TABS.forEach { def ->
                        val active = tab == def.key
                        val (tintTop, _) = bubblePalette(def.icon)
                        val interaction = remember { MutableInteractionSource() }
                        val pillBg by animateColorAsState(
                            targetValue = if (active) tintTop.copy(alpha = 0.18f) else Color.Transparent,
                            label = "dockPillBg",
                        )
                        val pillBorder by animateColorAsState(
                            targetValue = if (active) tintTop.copy(alpha = 0.52f) else Color.Transparent,
                            label = "dockPillBorder",
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (active) 1.06f else 0.96f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                            label = "dockIconScale",
                        )
                        Row(
                            Modifier
                                .bubbleScale(interaction, pressedScale = 0.92f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(pillBg)
                                .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    onClick = { tab = def.key },
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BubbleIcon(
                                kind = def.icon,
                                size = 32.dp,
                                active = active,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                def.label,
                                color = if (active) Palette.TextPrimary else Palette.TextSecondary,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
