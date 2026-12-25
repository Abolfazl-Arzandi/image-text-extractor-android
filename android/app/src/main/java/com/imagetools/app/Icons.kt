package com.imagetools.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class BubbleKind { Extract, Generate, Video, Tts, Stt, Vision, Chat, Tools, Jev, Settings }

/** Signature color gradient pair for each section's plush 3D bubble icon. */
fun bubblePalette(kind: BubbleKind): Pair<Color, Color> = when (kind) {
    BubbleKind.Extract -> Color(0xFF34F0B0) to Color(0xFF0D9488)
    BubbleKind.Generate -> Color(0xFFF472B6) to Color(0xFFBE185D)
    BubbleKind.Video -> Color(0xFFA78BFA) to Color(0xFF5B21B6)
    BubbleKind.Tts -> Color(0xFF38BDF8) to Color(0xFF0369A1)
    BubbleKind.Stt -> Color(0xFFFBBF24) to Color(0xFFD97706)
    BubbleKind.Vision -> Color(0xFF22D3EE) to Color(0xFF0E7490)
    BubbleKind.Chat -> Color(0xFF4ADE80) to Color(0xFF15803D)
    BubbleKind.Tools -> Color(0xFF818CF8) to Color(0xFF4338CA)
    BubbleKind.Jev -> Color(0xFFFB7185) to Color(0xFFBE123C)
    BubbleKind.Settings -> Color(0xFF94A3B8) to Color(0xFF334155)
}

/**
 * Glossy 3D Herculus brand mark: renders the exact launcher emblem inside a
 * soft luminous squircle bubble with a translucent mint-to-violet glass rim.
 */
@Composable
fun HerculusBrandMark(modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val shape = RoundedCornerShape(percent = 34)
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        // Ambient mint glow underneath
        Box(
            Modifier
                .offset(y = size * 0.08f)
                .size(size * 0.90f)
                .clip(shape)
                .background(Palette.Accent.copy(alpha = 0.28f))
        )
        Box(
            Modifier
                .size(size)
                .shadow(
                    elevation = 12.dp,
                    shape = shape,
                    ambientColor = Palette.Accent,
                    spotColor = Palette.Accent,
                )
                .clip(shape)
                .background(Color(0xFF0E121A))
                .border(
                    width = 1.2.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Palette.AccentBright.copy(alpha = 0.55f),
                            Palette.AccentViolet.copy(alpha = 0.30f),
                        )
                    ),
                    shape = shape,
                )
        ) {
            Image(
                painter = painterResource(id = R.drawable.herculus_icon),
                contentDescription = "Herculus",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Plush 3D bubble icon: soft squircle with tinted radial sheen, inner rim
 * highlight, glossy specular dome, and a crisp rounded white vector glyph.
 */
@Composable
fun BubbleIcon(
    kind: BubbleKind,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    active: Boolean = false,
) {
    val (topColor, bottomColor) = bubblePalette(kind)
    val shape = RoundedCornerShape(percent = 34)
    val surfaceBrush = if (active) {
        Brush.verticalGradient(colors = listOf(topColor, bottomColor))
    } else {
        Brush.verticalGradient(
            colors = listOf(
                topColor.copy(alpha = 0.34f),
                bottomColor.copy(alpha = 0.24f),
            )
        )
    }
    val borderBrush = Brush.verticalGradient(
        colors = if (active) {
            listOf(Color.White.copy(alpha = 0.65f), bottomColor.copy(alpha = 0.6f))
        } else {
            listOf(topColor.copy(alpha = 0.50f), Color.White.copy(alpha = 0.10f))
        }
    )

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        if (active) {
            // Soft colored ambient cushion glow under active bubble
            Box(
                Modifier
                    .offset(y = size * 0.10f)
                    .size(size * 0.90f)
                    .clip(shape)
                    .background(bottomColor.copy(alpha = 0.48f))
            )
        }
        Box(
            Modifier
                .size(size)
                .shadow(
                    elevation = if (active) 10.dp else 4.dp,
                    shape = shape,
                    ambientColor = if (active) bottomColor else Color.Black,
                    spotColor = if (active) bottomColor else Color.Black,
                )
                .clip(shape)
                .background(surfaceBrush)
                .border(width = if (active) 1.2.dp else 1.dp, brush = borderBrush, shape = shape)
        ) {
            Canvas(Modifier.size(size)) {
                val u = this.size.width / 48f
                // Top-left inflated dome specular highlight
                drawOval(
                    color = Color.White.copy(alpha = if (active) 0.36f else 0.18f),
                    topLeft = Offset(7f * u, 3.5f * u),
                    size = Size(22f * u, 11f * u),
                )
                // Tiny secondary specular bead
                drawCircle(
                    color = Color.White.copy(alpha = if (active) 0.28f else 0.12f),
                    radius = 2.2f * u,
                    center = Offset(34f * u, 9f * u),
                )
                val ink = if (active) Color.White else Color.White.copy(alpha = 0.92f)
                val stroke = Stroke(width = 2.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
                fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                    drawLine(
                        ink,
                        Offset(x1 * u, y1 * u),
                        Offset(x2 * u, y2 * u),
                        strokeWidth = 2.8f * u,
                        cap = StrokeCap.Round,
                    )
                fun circle(cx: Float, cy: Float, r: Float, filled: Boolean = false) {
                    if (filled) drawCircle(ink, r * u, Offset(cx * u, cy * u))
                    else drawCircle(ink, r * u, Offset(cx * u, cy * u), style = stroke)
                }
                fun rrect(x: Float, y: Float, w: Float, h: Float, r: Float) =
                    drawRoundRect(
                        ink,
                        Offset(x * u, y * u),
                        Size(w * u, h * u),
                        CornerRadius(r * u, r * u),
                        style = stroke,
                    )

                when (kind) {
                    BubbleKind.Extract -> {
                        rrect(14.5f, 9f, 19f, 30f, 5f)
                        line(19.5f, 18f, 28.5f, 18f)
                        line(19.5f, 24f, 28.5f, 24f)
                        line(19.5f, 30f, 25f, 30f)
                    }
                    BubbleKind.Generate -> {
                        circle(30.5f, 18f, 3.2f, filled = true)
                        val p = Path().apply {
                            moveTo(12f * u, 34f * u)
                            lineTo(20.5f * u, 23f * u)
                            lineTo(26.5f * u, 29.5f * u)
                            lineTo(31f * u, 24.5f * u)
                            lineTo(36.5f * u, 34f * u)
                        }
                        drawPath(p, ink, style = stroke)
                        rrect(11f, 12f, 26f, 24f, 6f)
                    }
                    BubbleKind.Video -> {
                        rrect(10.5f, 13.5f, 27f, 21f, 6f)
                        val p = Path().apply {
                            moveTo(20.5f * u, 18.8f * u)
                            lineTo(20.5f * u, 29.2f * u)
                            lineTo(30f * u, 24f * u)
                            close()
                        }
                        drawPath(p, ink)
                    }
                    BubbleKind.Tts -> {
                        val p = Path().apply {
                            moveTo(12.5f * u, 20.5f * u)
                            lineTo(17.5f * u, 20.5f * u)
                            lineTo(24.5f * u, 14.5f * u)
                            lineTo(24.5f * u, 33.5f * u)
                            lineTo(17.5f * u, 27.5f * u)
                            lineTo(12.5f * u, 27.5f * u)
                            close()
                        }
                        drawPath(p, ink)
                        drawArc(ink, -50f, 100f, false, Offset(23.5f * u, 17f * u), Size(14f * u, 14f * u), style = stroke)
                        drawArc(ink, -50f, 100f, false, Offset(23.5f * u, 12f * u), Size(24f * u, 24f * u), style = stroke)
                    }
                    BubbleKind.Stt -> {
                        rrect(19.5f, 9f, 9f, 17.5f, 4.5f)
                        drawArc(ink, 0f, 180f, false, Offset(14.5f * u, 16f * u), Size(19f * u, 18f * u), style = stroke)
                        line(24f, 34f, 24f, 39f)
                        line(18f, 39f, 30f, 39f)
                    }
                    BubbleKind.Vision -> {
                        val p = Path().apply {
                            moveTo(9.5f * u, 24f * u)
                            quadraticBezierTo(24f * u, 11.5f * u, 38.5f * u, 24f * u)
                            quadraticBezierTo(24f * u, 36.5f * u, 9.5f * u, 24f * u)
                        }
                        drawPath(p, ink, style = stroke)
                        circle(24f, 24f, 4.5f, filled = true)
                    }
                    BubbleKind.Chat -> {
                        rrect(10.5f, 11.5f, 27f, 18f, 7f)
                        val p = Path().apply {
                            moveTo(16.5f * u, 29.5f * u)
                            lineTo(16.5f * u, 36.5f * u)
                            lineTo(24f * u, 29.5f * u)
                        }
                        drawPath(p, ink, style = stroke)
                        circle(18f, 20.5f, 1.6f, filled = true)
                        circle(24f, 20.5f, 1.6f, filled = true)
                        circle(30f, 20.5f, 1.6f, filled = true)
                    }
                    BubbleKind.Tools -> {
                        line(12f, 16f, 36f, 16f)
                        line(12f, 24f, 36f, 24f)
                        line(12f, 32f, 36f, 32f)
                        circle(20f, 16f, 3.2f, filled = true)
                        circle(29.5f, 24f, 3.2f, filled = true)
                        circle(17.5f, 32f, 3.2f, filled = true)
                    }
                    BubbleKind.Jev -> {
                        val p = Path().apply {
                            moveTo(24f * u, 10f * u)
                            lineTo(36.5f * u, 24f * u)
                            lineTo(24f * u, 38f * u)
                            lineTo(11.5f * u, 24f * u)
                            close()
                        }
                        drawPath(p, ink, style = stroke)
                        circle(24f, 24f, 3.2f, filled = true)
                    }
                    BubbleKind.Settings -> {
                        circle(24f, 24f, 5.2f)
                        for (i in 0 until 6) {
                            val a = Math.toRadians(i * 60.0)
                            val x1 = 24f + 8.5f * kotlin.math.cos(a).toFloat()
                            val y1 = 24f + 8.5f * kotlin.math.sin(a).toFloat()
                            val x2 = 24f + 12.8f * kotlin.math.cos(a).toFloat()
                            val y2 = 24f + 12.8f * kotlin.math.sin(a).toFloat()
                            line(x1, y1, x2, y2)
                        }
                    }
                }
            }
        }
    }
}
