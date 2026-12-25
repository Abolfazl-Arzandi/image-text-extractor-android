package com.imagetools.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Springy bubble press scale driven by an interaction source. */
@Composable
fun Modifier.bubbleScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "bubbleScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Plush glass bubble card with a soft top-lit gradient border and generous padding. */
@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    badge: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(
                elevation = 10.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.45f),
                spotColor = Color.Black.copy(alpha = 0.45f),
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Palette.SurfaceTop, Palette.Surface)
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(Palette.BorderGlossTop, Palette.BorderGlossBottom)
                ),
                shape = shape,
            )
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (title != null) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(Palette.AccentBright, Palette.AccentCyan))
                        )
                )
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (badge != null) {
                    Text(
                        badge,
                        color = Palette.AccentBright,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Palette.AccentSoft)
                            .border(1.dp, Palette.Accent.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
        content()
    }
}

/** Smooth bubbly pill switcher. Uses equal segments for ≤3 options and
 *  switches to horizontal scrolling so custom provider names never squeeze. */
@Composable
fun ProviderToggle(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val trackShape = RoundedCornerShape(999.dp)
    if (options.size <= 3) {
        Row(
            modifier
                .fillMaxWidth()
                .clip(trackShape)
                .background(Palette.SurfaceInput)
                .border(1.dp, Palette.BorderSoft, trackShape)
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            options.forEach { (key, label) ->
                ProviderPill(
                    label = label,
                    isActive = key == selected,
                    onClick = { onSelect(key) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    } else {
        Row(
            modifier
                .fillMaxWidth()
                .clip(trackShape)
                .background(Palette.SurfaceInput)
                .border(1.dp, Palette.BorderSoft, trackShape)
                .horizontalScroll(rememberScrollState())
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { (key, label) ->
                ProviderPill(
                    label = label,
                    isActive = key == selected,
                    onClick = { onSelect(key) },
                    horizontalPadding = 16.dp,
                )
            }
        }
    }
}

@Composable
private fun ProviderPill(
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 10.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (isActive) Palette.TextPrimary else Color.Transparent,
        label = "pillBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (isActive) Palette.Background else Palette.TextSecondary,
        label = "pillText",
    )
    Box(
        modifier
            .bubbleScale(interaction, pressedScale = 0.94f)
            .shadow(
                elevation = if (isActive) 6.dp else 0.dp,
                shape = RoundedCornerShape(999.dp),
                ambientColor = Palette.Accent.copy(alpha = 0.35f),
                spotColor = Palette.Accent.copy(alpha = 0.35f),
            )
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = textColor,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Built-in provider options plus every user-added custom provider, so a
 *  custom provider appears in each section's switch exactly like Cloudflare,
 *  NVIDIA or OpenCode. */
fun providerToggleOptions(
    prefs: Prefs,
    builtins: List<Pair<String, String>>,
): List<Pair<String, String>> =
    builtins + prefs.customProviders().map { customProviderKey(it.id) to it.name }

/** The custom provider record for a section's current provider key, if any. */
fun customProviderFor(prefs: Prefs, providerKey: String): CustomProvider? =
    customIdFromKey(providerKey)?.let { prefs.customProvider(it) }

/** Glossy mint-to-cyan floating bubble primary CTA with spring press bounce. */
@Composable
fun PrimaryButton(
    text: String,
    enabled: Boolean = true,
    loading: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(999.dp)
    val showSpinner = loading || (!enabled && text.trimEnd().endsWith("…"))
    val activeBrush = Brush.horizontalGradient(
        colors = listOf(Palette.AccentBright, Palette.Accent, Palette.AccentCyan)
    )
    val disabledBrush = Brush.horizontalGradient(
        colors = listOf(Palette.SurfaceRaised, Palette.Surface)
    )
    Box(
        Modifier
            .fillMaxWidth()
            .bubbleScale(interaction, pressedScale = 0.96f)
            .shadow(
                elevation = if (enabled) 16.dp else 0.dp,
                shape = shape,
                ambientColor = Palette.Accent.copy(alpha = 0.55f),
                spotColor = Palette.Accent.copy(alpha = 0.55f),
            )
            .clip(shape)
            .background(if (enabled) activeBrush else disabledBrush)
            .border(
                width = 1.dp,
                color = if (enabled) Color.White.copy(alpha = 0.35f) else Palette.BorderSoft,
                shape = shape,
            )
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = shape,
            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = Palette.AccentText,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = Palette.TextSecondary,
            ),
        ) {
            if (showSpinner) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.4.dp,
                    color = Palette.Accent,
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(text, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.1.sp)
        }
    }
}

/** Pill-shaped soft glass secondary action button with spring press bounce. */
@Composable
fun SecondaryButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(999.dp)
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = shape,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (enabled) Palette.SurfaceRaised else Palette.SurfaceInput,
            contentColor = Palette.TextPrimary,
            disabledContainerColor = Palette.SurfaceInput,
            disabledContentColor = Palette.TextMuted,
        ),
        border = BorderStroke(
            1.dp,
            if (enabled) Palette.BorderGlossTop else Palette.BorderSoft,
        ),
        modifier = Modifier
            .bubbleScale(interaction, pressedScale = 0.95f)
            .height(46.dp),
    ) {
        Text(text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun FieldLabel(text: String) {
    Text(
        text,
        color = Palette.TextSecondary,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
    )
}

@Composable
fun HintText(text: String) {
    Text(
        text,
        color = Palette.TextMuted,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    )
}

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String = "",
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = if (label.isNotEmpty()) ({ Text(label, fontSize = 13.sp) }) else null,
        placeholder = if (placeholder.isNotEmpty()) ({ Text(placeholder, color = Palette.TextMuted) }) else null,
        singleLine = singleLine,
        minLines = minLines,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Palette.SurfaceInput,
            unfocusedContainerColor = Palette.SurfaceInput,
            focusedBorderColor = Palette.Accent.copy(alpha = 0.75f),
            unfocusedBorderColor = Palette.Border,
            focusedTextColor = Palette.TextPrimary,
            unfocusedTextColor = Palette.TextPrimary,
            focusedLabelColor = Palette.AccentBright,
            unfocusedLabelColor = Palette.TextMuted,
            cursorColor = Palette.Accent,
        ),
    )
}

@Composable
fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String = "",
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    var visible by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (label.isNotEmpty()) FieldLabel(label)
            Spacer(Modifier.weight(1f))
            Text(
                if (visible) "Hide" else "Show",
                color = Palette.AccentBright,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Palette.AccentSoft)
                    .clickable { visible = !visible }
                    .padding(horizontal = 11.dp, vertical = 4.dp),
            )
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Palette.SurfaceInput,
                unfocusedContainerColor = Palette.SurfaceInput,
                focusedBorderColor = Palette.Accent.copy(alpha = 0.75f),
                unfocusedBorderColor = Palette.Border,
                focusedTextColor = Palette.TextPrimary,
                unfocusedTextColor = Palette.TextPrimary,
                cursorColor = Palette.Accent,
            ),
        )
    }
}

/** Editable model selector with a rounded pill "Load models" action and scrollable menu. */
@Composable
fun ModelPicker(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    models: List<String>,
    onLoadModels: (() -> Unit)? = null,
    loadingModels: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FieldLabel(label)
            Spacer(Modifier.weight(1f))
            if (onLoadModels != null) {
                Text(
                    if (loadingModels) "Loading…" else "↻ Load models",
                    color = if (loadingModels) Palette.TextMuted else Palette.AccentBright,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (loadingModels) Palette.SurfaceRaised else Palette.AccentSoft)
                        .border(
                            1.dp,
                            if (loadingModels) Palette.BorderSoft else Palette.Accent.copy(alpha = 0.28f),
                            RoundedCornerShape(999.dp),
                        )
                        .clickable(enabled = !loadingModels, onClick = onLoadModels)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        Box {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                trailingIcon = {
                    TextButton(onClick = { expanded = true }) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Palette.SurfaceRaised)
                                .border(1.dp, Palette.BorderSoft, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("▾", color = Palette.TextPrimary, fontSize = 14.sp)
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Palette.SurfaceInput,
                    unfocusedContainerColor = Palette.SurfaceInput,
                    focusedBorderColor = Palette.Accent.copy(alpha = 0.75f),
                    unfocusedBorderColor = Palette.Border,
                    focusedTextColor = Palette.TextPrimary,
                    unfocusedTextColor = Palette.TextPrimary,
                    cursorColor = Palette.Accent,
                ),
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier
                    .background(Palette.SurfaceTop)
                    .border(1.dp, Palette.Border, RoundedCornerShape(16.dp)),
            ) {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    models.forEach { model ->
                        val isCurrent = model == value
                        DropdownMenuItem(
                            text = {
                                Text(
                                    model,
                                    fontSize = 13.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurrent) Palette.AccentBright else Palette.TextPrimary,
                                )
                            },
                            onClick = {
                                onValueChange(model)
                                expanded = false
                            },
                        )
                    }
                    if (models.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("No models loaded yet", fontSize = 13.sp, color = Palette.TextMuted) },
                            onClick = { expanded = false },
                        )
                    }
                }
            }
        }
    }
}

/** Screen scaffold: modern hero heading + scrollable cards + comfortable bottom clearance. */
@Composable
fun ScreenColumn(
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(subtitle, color = Palette.TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)
        }
        content()
        Spacer(Modifier.height(14.dp))
    }
}

/** Pill status bubble with semantic dot color (success, progress, error, or neutral). */
@Composable
fun StatusText(text: String) {
    if (text.isBlank()) return
    val lower = text.lowercase()
    val (dot, bg, fg) = when {
        listOf("fail", "error", "could not", "missing", "crash").any { it in lower } ->
            Triple(Palette.Danger, Palette.DangerSoft, Palette.Danger)
        listOf("finished", "saved", "copied", "loaded", "done", "received", "generated", "latest version", "allowed").any { it in lower } ->
            Triple(Palette.Success, Palette.SuccessSoft, Palette.TextPrimary)
        text.contains("…") || listOf("downloading", "checking", "running", "polling").any { it in lower } ->
            Triple(Palette.Info, Palette.InfoSoft, Palette.TextPrimary)
        else ->
            Triple(Palette.TextMuted, Palette.SurfaceRaised.copy(alpha = 0.7f), Palette.TextSecondary)
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, dot.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dot)
        )
        Text(text, color = fg, fontSize = 12.5.sp, lineHeight = 17.sp)
    }
}

/** Recessed plush output bubble with selectable copy-ready text. */
@Composable
fun OutputTextBox(text: String, mono: Boolean = false) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.SurfaceInput)
            .border(1.dp, Palette.Border, shape)
            .padding(16.dp)
    ) {
        SelectionContainer {
            Text(
                text.ifBlank { "Results will appear here…" },
                color = if (text.isBlank()) Palette.TextMuted else Palette.TextPrimary,
                fontSize = if (mono) 12.sp else 14.sp,
                lineHeight = if (mono) 18.sp else 21.sp,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            )
        }
    }
}

/** Rounded glass frame for image previews and generated artwork. */
@Composable
fun PreviewImageFrame(
    bitmap: ImageBitmap,
    contentDescription: String,
    maxHeight: Dp = 260.dp,
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.SurfaceInput)
            .border(1.dp, Palette.BorderGlossTop, shape)
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .clip(shape),
        )
    }
}

fun Modifier.spacerWidth(w: Int) = this.width(w.dp)

@Composable
fun rememberSaveTextLauncher(onSaved: (String) -> Unit): androidx.activity.compose.ManagedActivityResultLauncher<String, android.net.Uri?> {
    return androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> if (uri != null) onSaved(uri.toString()) }
}
