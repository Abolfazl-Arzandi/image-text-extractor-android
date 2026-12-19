package com.imagetools.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class BubbleKind { Extract, Generate, Video, Tts, Stt, Vision, Chat, Tools, Jev, Settings }

/**
 * Bubbly icon: a squircle blob with a soft drop shadow, a vertical sheen
 * gradient, a top highlight ellipse and one simple white glyph drawn on top.
 * The shadow + highlight give the "inflated bubble" depth, on a black/white UI.
 */
@Composable
fun BubbleIcon(kind: BubbleKind, modifier: Modifier = Modifier, size: Dp = 42.dp, active: Boolean = false) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        // soft ground shadow (offset dark copy of the blob)
        Box(
            Modifier
                .offset(y = size * 0.10f)
                .size(size * 0.92f)
                .clip(RoundedCornerShape(32))
                .background(Color.Black.copy(alpha = 0.45f))
        )
        Box(
            Modifier
                .size(size)
                .shadow(10.dp, RoundedCornerShape(32))
                .clip(RoundedCornerShape(32))
                .background(
                    Brush.verticalGradient(
                        colors = if (active) listOf(Color(0xFF3A3A3C), Color(0xFF262628))
                        else listOf(Color(0xFF2C2C2E), Color(0xFF161617))
                    )
                )
                .border(1.dp, Color(0xFF3A3A3C), RoundedCornerShape(32))
        ) {
            Canvas(Modifier.size(size)) {
                val u = this.size.width / 48f
                // top-left gloss highlight
                drawOval(
                    color = Color.White.copy(alpha = 0.20f),
                    topLeft = Offset(8f * u, 4f * u),
                    size = Size(20f * u, 11f * u)
                )
                val stroke = Stroke(width = 2.6f * u, cap = StrokeCap.Round)
                val ink = Color.White
                fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                    drawLine(ink, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), strokeWidth = 2.6f * u, cap = StrokeCap.Round)
                fun circle(cx: Float, cy: Float, r: Float, filled: Boolean = false) {
                    if (filled) drawCircle(ink, r * u, Offset(cx * u, cy * u))
                    else drawCircle(ink, r * u, Offset(cx * u, cy * u), style = stroke)
                }
                fun rrect(x: Float, y: Float, w: Float, h: Float, r: Float) =
                    drawRoundRect(ink, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u, r * u), style = stroke)
                when (kind) {
                    BubbleKind.Extract -> { // document with text lines
                        rrect(15f, 9f, 18f, 30f, 4f)
                        line(20f, 18f, 28f, 18f); line(20f, 24f, 28f, 24f); line(20f, 30f, 25f, 30f)
                    }
                    BubbleKind.Generate -> { // mountains + sun
                        circle(31f, 17f, 3.5f, filled = true)
                        val p = Path().apply {
                            moveTo(12f * u, 36f * u); lineTo(21f * u, 24f * u)
                            lineTo(27f * u, 31f * u); lineTo(31f * u, 26f * u); lineTo(38f * u, 36f * u)
                        }
                        drawPath(p, ink, style = stroke)
                        rrect(11f, 12f, 26f, 24f, 5f)
                    }
                    BubbleKind.Video -> { // play button in a rounded screen
                        rrect(11f, 14f, 26f, 20f, 5f)
                        val p = Path().apply {
                            moveTo(21f * u, 19f * u); lineTo(21f * u, 29f * u); lineTo(30f * u, 24f * u); close()
                        }
                        drawPath(p, ink)
                    }
                    BubbleKind.Tts -> { // speaker + sound arcs
                        val p = Path().apply {
                            moveTo(13f * u, 21f * u); lineTo(18f * u, 21f * u)
                            lineTo(25f * u, 15f * u); lineTo(25f * u, 33f * u)
                            lineTo(18f * u, 27f * u); lineTo(13f * u, 27f * u); close()
                        }
                        drawPath(p, ink)
                        drawArc(ink, -50f, 100f, false, Offset(24f * u, 17f * u), Size(14f * u, 14f * u), style = stroke)
                        drawArc(ink, -50f, 100f, false, Offset(24f * u, 12f * u), Size(24f * u, 24f * u), style = stroke)
                    }
                    BubbleKind.Stt -> { // microphone
                        rrect(20f, 9f, 8f, 17f, 4f)
                        drawArc(ink, 0f, 180f, false, Offset(15f * u, 16f * u), Size(18f * u, 18f * u), style = stroke)
                        line(24f, 34f, 24f, 39f); line(18f, 39f, 30f, 39f)
                    }
                    BubbleKind.Vision -> { // eye
                        val p = Path().apply {
                            moveTo(10f * u, 24f * u); quadraticBezierTo(24f * u, 12f * u, 38f * u, 24f * u)
                            quadraticBezierTo(24f * u, 36f * u, 10f * u, 24f * u)
                        }
                        drawPath(p, ink, style = stroke)
                        circle(24f, 24f, 4.5f, filled = true)
                    }
                    BubbleKind.Chat -> { // speech bubble
                        rrect(11f, 12f, 26f, 17f, 6f)
                        val p = Path().apply {
                            moveTo(17f * u, 29f * u); lineTo(17f * u, 36f * u); lineTo(24f * u, 29f * u)
                        }
                        drawPath(p, ink, style = stroke)
                        circle(18f, 20.5f, 1.4f, filled = true)
                        circle(24f, 20.5f, 1.4f, filled = true)
                        circle(30f, 20.5f, 1.4f, filled = true)
                    }
                    BubbleKind.Tools -> { // sliders
                        line(12f, 16f, 36f, 16f); line(12f, 24f, 36f, 24f); line(12f, 32f, 36f, 32f)
                        circle(20f, 16f, 3f, filled = true)
                        circle(29f, 24f, 3f, filled = true)
                        circle(17f, 32f, 3f, filled = true)
                    }
                    BubbleKind.Jev -> { // decision diamond
                        val p = Path().apply {
                            moveTo(24f * u, 10f * u); lineTo(36f * u, 24f * u)
                            lineTo(24f * u, 38f * u); lineTo(12f * u, 24f * u); close()
                        }
                        drawPath(p, ink, style = stroke)
                        circle(24f, 24f, 3f, filled = true)
                    }
                    BubbleKind.Settings -> { // gear
                        circle(24f, 24f, 5f)
                        for (i in 0 until 6) {
                            val a = Math.toRadians(i * 60.0)
                            val x1 = 24f + 8.5f * kotlin.math.cos(a).toFloat()
                            val y1 = 24f + 8.5f * kotlin.math.sin(a).toFloat()
                            val x2 = 24f + 12.5f * kotlin.math.cos(a).toFloat()
                            val y2 = 24f + 12.5f * kotlin.math.sin(a).toFloat()
                            line(x1, y1, x2, y2)
                        }
                    }
                }
            }
        }
    }
}
