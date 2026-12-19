package com.imagetools.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Soft bordered card with generous padding — the one container style everywhere. */
@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.Surface)
            .border(1.dp, Palette.Border, RoundedCornerShape(20.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (title != null) {
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        content()
    }
}

/** Segmented provider switch (e.g. NVIDIA | Cloudflare | OpenCode). */
@Composable
fun ProviderToggle(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(Palette.SurfaceRaised)
            .border(1.dp, Palette.Border, RoundedCornerShape(999.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (key, label) ->
            val isActive = key == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isActive) Palette.TextPrimary else Palette.SurfaceRaised)
                    .clickable { onSelect(key) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (isActive) ColorBlack else Palette.TextSecondary,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

private val ColorBlack = androidx.compose.ui.graphics.Color.Black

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

/** The single green action on a screen — everything else stays neutral. */
@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Palette.Accent,
            contentColor = Palette.AccentText,
            disabledContainerColor = Palette.SurfaceRaised,
            disabledContentColor = Palette.TextMuted,
        ),
    ) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SecondaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = Palette.TextPrimary,
            disabledContentColor = Palette.TextMuted,
        ),
        border = androidx.compose.foundation.BorderStroke(1.dp, Palette.Border),
        modifier = Modifier.height(48.dp),
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun FieldLabel(text: String) {
    Text(text, color = Palette.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
}

@Composable
fun HintText(text: String) {
    Text(text, color = Palette.TextMuted, fontSize = 12.sp)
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
        label = if (label.isNotEmpty()) ({ Text(label) }) else null,
        placeholder = if (placeholder.isNotEmpty()) ({ Text(placeholder, color = Palette.TextMuted) }) else null,
        singleLine = singleLine,
        minLines = minLines,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Palette.SurfaceRaised,
            unfocusedContainerColor = Palette.SurfaceRaised,
            focusedBorderColor = ColorSoftWhite,
            unfocusedBorderColor = Palette.Border,
            focusedTextColor = Palette.TextPrimary,
            unfocusedTextColor = Palette.TextPrimary,
            focusedLabelColor = Palette.TextSecondary,
            unfocusedLabelColor = Palette.TextMuted,
            cursorColor = Palette.TextPrimary,
        ),
    )
}

private val ColorSoftWhite = androidx.compose.ui.graphics.Color(0xFF8A8A8A)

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
            TextButton(onClick = { visible = !visible }) {
                Text(if (visible) "Hide" else "Show", color = Palette.TextSecondary, fontSize = 13.sp)
            }
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Palette.SurfaceRaised,
                unfocusedContainerColor = Palette.SurfaceRaised,
                focusedBorderColor = ColorSoftWhite,
                unfocusedBorderColor = Palette.Border,
                focusedTextColor = Palette.TextPrimary,
                unfocusedTextColor = Palette.TextPrimary,
                cursorColor = Palette.TextPrimary,
            ),
        )
    }
}

/** Model dropdown: a text field (editable) with a scrollable menu of model ids. */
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
                TextButton(onClick = onLoadModels, enabled = !loadingModels) {
                    Text(if (loadingModels) "Loading…" else "Load models",
                        color = Palette.TextSecondary, fontSize = 13.sp)
                }
            }
        }
        Box {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                trailingIcon = {
                    TextButton(onClick = { expanded = true }) {
                        Text("▾", color = Palette.TextSecondary, fontSize = 16.sp)
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Palette.SurfaceRaised,
                    unfocusedContainerColor = Palette.SurfaceRaised,
                    focusedBorderColor = ColorSoftWhite,
                    unfocusedBorderColor = Palette.Border,
                    focusedTextColor = Palette.TextPrimary,
                    unfocusedTextColor = Palette.TextPrimary,
                    cursorColor = Palette.TextPrimary,
                ),
            )
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                Column(Modifier.height(320.dp).verticalScroll(rememberScrollState())) {
                    models.forEach { model ->
                        DropdownMenuItem(
                            text = { Text(model, fontSize = 13.sp) },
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

/** Screen scaffold: title + subtitle + scrollable content with breathing room. */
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
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(subtitle, color = Palette.TextSecondary, fontSize = 14.sp)
        }
        content()
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun StatusText(text: String) {
    if (text.isNotEmpty()) {
        Text(text, color = Palette.TextMuted, fontSize = 13.sp)
    }
}

@Composable
fun OutputTextBox(text: String, mono: Boolean = false) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.SurfaceRaised)
            .border(1.dp, Palette.Border, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        androidx.compose.foundation.text.selection.SelectionContainer {
            Text(
                text.ifBlank { "—" },
                color = Palette.TextPrimary,
                fontSize = if (mono) 12.sp else 14.sp,
                fontFamily = if (mono) androidx.compose.ui.text.font.FontFamily.Monospace
                else androidx.compose.ui.text.font.FontFamily.Default,
            )
        }
    }
}

fun Modifier.spacerWidth(w: Int) = this.width(w.dp)

@Composable
fun rememberSaveTextLauncher(onSaved: (String) -> Unit): androidx.activity.compose.ManagedActivityResultLauncher<String, android.net.Uri?> {
    return androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> if (uri != null) onSaved(uri.toString()) }
}
