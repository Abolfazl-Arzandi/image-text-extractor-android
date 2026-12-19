package com.imagetools.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shared live OpenCode catalogue (refreshed by any Load models button). */
object OcCatalog {
    var models by mutableStateOf(OC_CURATED_MODELS)
    var loading by mutableStateOf(false)
}

fun ocModelsOfType(type: String): List<OcModel> = OcCatalog.models.filter { it.type == type }
fun ocChatIds(): List<String> = ocModelsOfType("chat").map { it.id }
fun ocVisionIds(): List<String> = ocModelsOfType("chat").filter { it.hasImage }.map { it.id }
fun ocInfo(id: String): OcModel? = OcCatalog.models.firstOrNull { it.id == id }

// ---------------------------------------------------------------------------
// Extract text (image or PDF, NVIDIA / Cloudflare / OpenCode)
// ---------------------------------------------------------------------------

@Composable
fun ExtractScreen(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(prefs.get("extract_provider", "nvidia")) }
    var nvidiaModel by remember { mutableStateOf(prefs.get("extract_nv_model", NVIDIA_DEFAULT_MODEL).ifBlank { NVIDIA_DEFAULT_MODEL }) }
    var cfModel by remember { mutableStateOf(prefs.get("extract_cf_model", CF_VISION_MODELS[0])) }
    var ocModel by remember { mutableStateOf(prefs.get("extract_oc_model", "nemotron-3.5-super-vl-free")) }
    var custModel by remember { mutableStateOf(prefs.get("extract_custom_model", "")) }
    var nvidiaModels by remember { mutableStateOf(NVIDIA_VISION_MODELS) }
    var cfModels by remember { mutableStateOf(CF_VISION_MODELS) }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var sourceLabel by remember { mutableStateOf("No image or PDF selected") }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var urlText by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loadingModels by remember { mutableStateOf(false) }
    var pendingSaveBytes by remember { mutableStateOf<ByteArray?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val bytes = pendingSaveBytes
        if (uri != null && bytes != null) {
            scope.launch(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                withContext(Dispatchers.Main) { status = "Text saved" }
            }
        }
    }

    fun setSource(uri: Uri, isPdf: Boolean) {
        scope.launch {
            try {
                if (isPdf) {
                    pdfUri = uri; imageUri = null
                    sourceLabel = "PDF selected"
                    preview = null
                } else {
                    imageUri = uri; pdfUri = null
                    sourceLabel = uri.lastPathSegment?.substringAfterLast('/') ?: "Image selected"
                    preview = withContext(Dispatchers.IO) {
                        runCatching { decodeBitmapDownscaled(context, uri, 640) }.getOrNull()
                    }
                }
                urlText = ""
            } catch (e: Exception) {
                status = "Could not open the selected file: ${e.message}"
            }
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) setSource(uri, false)
    }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) setSource(uri, true)
    }

    fun loadModels() {
        loadingModels = true
        scope.launch {
            try {
                when (provider) {
                    "nvidia" -> {
                        val key = prefs.nvidiaKey
                        if (key.isBlank()) { status = "Enter the NVIDIA key in Settings first."; return@launch }
                        nvidiaModels = fetchNvidiaModels(key)
                        LogStore.log("Loaded ${nvidiaModels.size} NVIDIA vision models")
                    }
                    "cloudflare" -> {
                        if (prefs.cfAccount.isBlank() || prefs.cfToken.isBlank()) {
                            status = "Enter Cloudflare Account ID + token in Settings first."; return@launch
                        }
                        cfModels = fetchCfModels(prefs.cfAccount, prefs.cfToken, "Image Classification")
                        LogStore.log("Loaded ${cfModels.size} Cloudflare vision models")
                    }
                    else -> {
                        val custom = customProviderFor(prefs, provider)
                        if (custom != null) {
                            val ids = fetchCustomModels(custom.baseUrl, custom.apiKey, custom.protocol)
                            prefs.upsertCustomProvider(custom.copy(models = ids))
                            LogStore.log("Loaded ${ids.size} models from custom provider ${custom.name}")
                        } else {
                            val models = fetchOcModels(prefs.ocKey)
                            OcCatalog.models = models
                            LogStore.log("Loaded ${models.size} OpenCode models")
                        }
                    }
                }
                status = "Models loaded"
            } catch (e: Exception) {
                status = "Could not load models: ${e.message}"
                LogStore.log("Model load failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
            } finally {
                loadingModels = false
            }
        }
    }

    fun runExtract() {
        val hasUrl = urlText.isNotBlank()
        if (!hasUrl && imageUri == null && pdfUri == null) {
            status = "Choose an image or a PDF, or enter an image link."
            return
        }
        busy = true
        val customProvider = customProviderFor(prefs, provider)
        val model = when {
            provider == "nvidia" -> nvidiaModel
            provider == "cloudflare" -> cfModel
            customProvider != null -> custModel.ifBlank { customProvider.models.firstOrNull().orEmpty() }
            else -> ocModel
        }
        status = "Extracting…"
        LogStore.log("Extraction started: provider=$provider model=$model")
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    when {
                        customProvider != null -> {
                            if (model.isBlank()) throw RuntimeException(
                                "No model configured for ${customProvider.name}. Add model IDs in the Settings tab.")
                            if (pdfUri != null) {
                                val sb = StringBuilder()
                                forEachPdfPage(context, pdfUri!!) { bmp, page, total ->
                                    withContext(Dispatchers.Main) { status = "Extracting page $page of $total…" }
                                    val bytes = bitmapToBytes(bmp, android.graphics.Bitmap.CompressFormat.PNG)
                                    val text = runCatching {
                                        customChat(customProvider, model, OCR_PROMPT,
                                            imageBytes = bytes, imageMime = "image/png")
                                    }.getOrElse { "[Page $page could not be extracted: ${it.message}]" }
                                    withContext(Dispatchers.Main) {
                                        if (sb.isNotEmpty()) sb.append("\n\n")
                                        sb.append("--- Page $page ---\n").append(text)
                                        output = sb.toString()
                                    }
                                }
                                sb.toString()
                            } else {
                                val bytes = when {
                                    hasUrl -> downloadBytes(urlText.trim())
                                    imageUri != null -> bitmapToBytes(
                                        decodeBitmapDownscaled(context, imageUri!!, 1600),
                                        android.graphics.Bitmap.CompressFormat.JPEG, 88)
                                    else -> throw RuntimeException("No image selected.")
                                }
                                customChat(customProvider, model, OCR_PROMPT, imageBytes = bytes)
                            }
                        }
                        provider == "cloudflare" -> {
                            val acc = prefs.cfAccount; val tok = prefs.cfToken
                            if (acc.isBlank() || tok.isBlank()) throw RuntimeException(
                                "Cloudflare Account ID/token missing — add them in the Settings tab.")
                            if (pdfUri != null) {
                                val sb = StringBuilder()
                                forEachPdfPage(context, pdfUri!!) { bmp, page, total ->
                                    withContext(Dispatchers.Main) { status = "Extracting page $page of $total…" }
                                    val text = runCatching {
                                        cfVision(acc, tok, model,
                                            bitmapToBytes(bmp, android.graphics.Bitmap.CompressFormat.JPEG, 88),
                                            OCR_PROMPT)
                                    }.getOrElse { "[Page $page could not be extracted: ${it.message}]" }
                                    withContext(Dispatchers.Main) {
                                        if (sb.isNotEmpty()) sb.append("\n\n")
                                        sb.append("--- Page $page ---\n").append(text)
                                        output = sb.toString()
                                    }
                                }
                                sb.toString()
                            } else {
                                val juli = imageUri
                                val bytes = when {
                                    juli != null -> bitmapToBytes(
                                        decodeBitmapDownscaled(context, juli, 1600),
                                        android.graphics.Bitmap.CompressFormat.JPEG, 88)
                                    else -> throw RuntimeException("No image selected.")
                                }
                                cfVision(acc, tok, model, bytes, OCR_PROMPT)
                            }
                        }
                        provider == "opencode" -> {
                            val key = prefs.ocKey
                            if (key.isBlank()) throw RuntimeException(
                                "OpenCode API key missing — add it in the Settings tab.")
                            val info = ocInfo(model)
                            val (protocol, baseUrl) = resolveOcChatRoute(info)
                            if (pdfUri != null) {
                                val sb = StringBuilder()
                                forEachPdfPage(context, pdfUri!!) { bmp, page, total ->
                                    withContext(Dispatchers.Main) { status = "Extracting page $page of $total…" }
                                    val dataUrl = bytesToDataUrl(
                                        bitmapToBytes(bmp, android.graphics.Bitmap.CompressFormat.PNG),
                                        "image/png")
                                    val text = runCatching {
                                        ocChat(key, model, OCR_PROMPT,
                                            imageDataUrl = dataUrl, protocol = protocol, baseUrl = baseUrl)
                                    }.getOrElse { "[Page $page could not be extracted: ${it.message}]" }
                                    withContext(Dispatchers.Main) {
                                        if (sb.isNotEmpty()) sb.append("\n\n")
                                        sb.append("--- Page $page ---\n").append(text)
                                        output = sb.toString()
                                    }
                                }
                                sb.toString()
                            } else {
                                val dataUrl = when {
                                    hasUrl -> urlText.trim()
                                    imageUri != null -> bytesToDataUrl(
                                        bitmapToBytes(decodeBitmapDownscaled(context, imageUri!!, 1600),
                                            android.graphics.Bitmap.CompressFormat.JPEG, 88),
                                        "image/jpeg")
                                    else -> throw RuntimeException("No image selected.")
                                }
                                ocChat(key, model, OCR_PROMPT, imageDataUrl = dataUrl,
                                    protocol = protocol, baseUrl = baseUrl)
                            }
                        }
                        else -> { // nvidia
                            val key = prefs.nvidiaKey
                            if (key.isBlank()) throw RuntimeException(
                                "NVIDIA API key missing — add it in the Settings tab.")
                            if (pdfUri != null) {
                                val sb = StringBuilder()
                                forEachPdfPage(context, pdfUri!!) { bmp, page, total ->
                                    withContext(Dispatchers.Main) { status = "Extracting page $page of $total…" }
                                    val dataUrl = bytesToDataUrl(
                                        bitmapToBytes(bmp, android.graphics.Bitmap.CompressFormat.PNG),
                                        "image/png")
                                    val text = runCatching { nvidiaOcr(key, model, dataUrl) }
                                        .getOrElse { "[Page $page could not be extracted: ${it.message}]" }
                                    withContext(Dispatchers.Main) {
                                        if (sb.isNotEmpty()) sb.append("\n\n")
                                        sb.append("--- Page $page ---\n").append(text)
                                        output = sb.toString()
                                    }
                                }
                                sb.toString()
                            } else {
                                val dataUrl = when {
                                    hasUrl -> urlText.trim()
                                    imageUri != null -> bytesToDataUrl(
                                        bitmapToBytes(decodeBitmapDownscaled(context, imageUri!!, 1600),
                                            android.graphics.Bitmap.CompressFormat.JPEG, 88),
                                        "image/jpeg")
                                    else -> throw RuntimeException("No image selected.")
                                }
                                nvidiaOcr(key, model, dataUrl)
                            }
                        }
                    }
                }
                output = result
                status = "Text extraction finished"
                LogStore.log("Text extraction finished (${result.length} characters)")
            } catch (e: Exception) {
                status = "Text extraction failed"
                LogStore.log("Text extraction failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
                if (output.isBlank()) output = "Error: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    ScreenColumn("Extract text", "Text from an image, or page by page from a PDF") {
        SectionCard("Provider") {
            ProviderToggle(
                options = providerToggleOptions(
                    prefs,
                    listOf("nvidia" to "NVIDIA", "cloudflare" to "Cloudflare", "opencode" to "OpenCode")),
                selected = provider,
                onSelect = { provider = it; prefs.put("extract_provider", it) },
            )
            val custom = customProviderFor(prefs, provider)
            when {
                provider == "nvidia" -> ModelPicker("NVIDIA vision model", nvidiaModel,
                    { nvidiaModel = it; prefs.put("extract_nv_model", it) },
                    nvidiaModels, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                provider == "cloudflare" -> ModelPicker("Cloudflare vision model", cfModel,
                    { cfModel = it; prefs.put("extract_cf_model", it) },
                    cfModels, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                custom != null -> {
                    ModelPicker("${custom.name} model", custModel,
                        { custModel = it; prefs.put("extract_custom_model", it) },
                        custom.models, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                    if (custom.models.isEmpty()) {
                        HintText("No models saved for this provider yet — add them in Settings or tap Load models.")
                    }
                }
                else -> ModelPicker("OpenCode vision model", ocModel,
                    { ocModel = it; prefs.put("extract_oc_model", it) },
                    ocVisionIds(), onLoadModels = { loadModels() }, loadingModels = loadingModels)
            }
        }

        SectionCard("Image or PDF") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Pick image", enabled = !busy) { pickImage.launch(arrayOf("image/*")) }
                SecondaryButton("Pick PDF", enabled = !busy) { pickPdf.launch(arrayOf("application/pdf")) }
            }
            StatusText(sourceLabel)
            preview?.let { bmp ->
                Image(bmp.asImageBitmap(), contentDescription = "Selected image",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp))
            }
            AppTextField(urlText, { urlText = it }, label = "Image link (optional)")
        }

        PrimaryButton(if (busy) "Extracting…" else "Extract text", enabled = !busy) { runExtract() }

        SectionCard("Extracted text") {
            OutputTextBox(output)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Copy", enabled = output.isNotBlank()) {
                    // clipboard via context
                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("extracted", output))
                    status = "Copied"
                }
                SecondaryButton("Save file", enabled = output.isNotBlank()) {
                    pendingSaveBytes = output.toByteArray(Charsets.UTF_8)
                    saveLauncher.launch("extracted_text.txt")
                }
            }
        }
        StatusText(status)
    }
}

// ---------------------------------------------------------------------------
// Generate image (Cloudflare / OpenCode)
// ---------------------------------------------------------------------------

@Composable
fun GenerateScreen(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(prefs.get("gen_provider", "cloudflare")) }
    var cfModel by remember { mutableStateOf(prefs.get("gen_cf_model", "@cf/black-forest-labs/flux-1-schnell")) }
    var ocModel by remember { mutableStateOf(prefs.get("gen_oc_model", "gpt-image-2.5-sunburst")) }
    var custModel by remember { mutableStateOf(prefs.get("gen_custom_model", "")) }
    var cfModels by remember { mutableStateOf(CF_IMAGE_MODELS) }
    var prompt by remember { mutableStateOf("") }
    var negative by remember { mutableStateOf("") }
    var size by remember { mutableStateOf("1024 x 1024") }
    var steps by remember { mutableStateOf("4") }
    var guidance by remember { mutableStateOf("7.5") }
    var seed by remember { mutableStateOf("") }
    var resultBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var resultBytes by remember { mutableStateOf<ByteArray?>(null) }
    var resultInfo by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loadingModels by remember { mutableStateOf(false) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val bytes = resultBytes
        if (uri != null && bytes != null) {
            scope.launch(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                withContext(Dispatchers.Main) { status = "Image saved" }
            }
        }
    }

    fun loadModels() {
        loadingModels = true
        scope.launch {
            try {
                val custom = customProviderFor(prefs, provider)
                if (custom != null) {
                    val ids = fetchCustomModels(custom.baseUrl, custom.apiKey, custom.protocol)
                    prefs.upsertCustomProvider(custom.copy(models = ids))
                    status = "Loaded ${ids.size} models from ${custom.name}"
                    LogStore.log("Loaded ${ids.size} models from custom provider ${custom.name}")
                } else if (provider == "cloudflare") {
                    if (prefs.cfAccount.isBlank() || prefs.cfToken.isBlank()) {
                        status = "Enter Cloudflare Account ID + token in Settings first."; return@launch
                    }
                    cfModels = fetchCfModels(prefs.cfAccount, prefs.cfToken, "Text-to-Image")
                    LogStore.log("Loaded ${cfModels.size} Cloudflare image models")
                } else {
                    OcCatalog.models = fetchOcModels(prefs.ocKey)
                    LogStore.log("Loaded ${OcCatalog.models.size} OpenCode models")
                }
                status = "Models loaded"
            } catch (e: Exception) {
                status = "Could not load models: ${e.message}"
                LogStore.log("Model load failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
            } finally { loadingModels = false }
        }
    }

    fun generate() {
        if (prompt.isBlank()) { status = "Write a prompt first."; return }
        busy = true
        status = "Generating…"
        val customProvider = customProviderFor(prefs, provider)
        val model = when {
            provider == "cloudflare" -> cfModel
            customProvider != null -> custModel.ifBlank { customProvider.models.firstOrNull().orEmpty() }
            else -> ocModel
        }
        LogStore.log("Image generation started: provider=$provider model=$model")
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    if (customProvider != null) {
                        if (model.isBlank()) throw RuntimeException(
                            "No model configured for ${customProvider.name}. Add model IDs in the Settings tab.")
                        customGenerateImage(customProvider, model, prompt)
                    } else if (provider == "cloudflare") {
                        val acc = prefs.cfAccount; val tok = prefs.cfToken
                        if (acc.isBlank() || tok.isBlank()) throw RuntimeException(
                            "Cloudflare Account ID/token missing — add them in the Settings tab.")
                        val (w, h) = size.split(" x ").mapNotNull { it.trim().toIntOrNull() }
                            .let { if (it.size == 2) it[0] to it[1] else 1024 to 1024 }
                        cfGenerateImage(
                            acc, tok, model, prompt, negative.ifBlank { null }, w, h,
                            steps.toIntOrNull() ?: 4, guidance.toDoubleOrNull() ?: 7.5,
                            seed.toIntOrNull(),
                        )
                    } else {
                        val key = prefs.ocKey
                        if (key.isBlank()) throw RuntimeException(
                            "OpenCode API key missing — add it in the Settings tab.")
                        ocGenerateImage(key, model, prompt, ocInfo(model))
                    }
                }
                resultBytes = bytes
                val bmp = withContext(Dispatchers.IO) {
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
                resultBitmap = bmp
                resultInfo = bmp?.let { "${it.width} x ${it.height}" } ?: ""
                status = "Image generated"
                LogStore.log("Image generation finished")
            } catch (e: Exception) {
                status = "Image generation failed: ${e.message}"
                LogStore.log("Image generation failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
            } finally { busy = false }
        }
    }

    ScreenColumn("Generate image", "Creates an image from a text prompt") {
        SectionCard("Provider") {
            ProviderToggle(
                options = providerToggleOptions(
                    prefs, listOf("cloudflare" to "Cloudflare", "opencode" to "OpenCode")),
                selected = provider,
                onSelect = { provider = it; prefs.put("gen_provider", it) },
            )
            val custom = customProviderFor(prefs, provider)
            when {
                provider == "cloudflare" -> ModelPicker("Cloudflare model", cfModel,
                    { cfModel = it; prefs.put("gen_cf_model", it) },
                    cfModels, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                custom != null -> {
                    ModelPicker("${custom.name} image model", custModel,
                        { custModel = it; prefs.put("gen_custom_model", it) },
                        custom.models, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                    if (custom.protocol == "anthropic") {
                        HintText("Anthropic-compatible providers have no image endpoint — generation will fail; use an OpenAI-compatible provider.")
                    } else if (custom.models.isEmpty()) {
                        HintText("No models saved for this provider yet — add them in Settings or tap Load models.")
                    }
                }
                else -> {
                    ModelPicker("OpenCode image model", ocModel,
                        { ocModel = it; prefs.put("gen_oc_model", it) },
                        ocModelsOfType("image").map { it.id },
                        onLoadModels = { loadModels() }, loadingModels = loadingModels)
                    HintText("Only the prompt is used with OpenCode; size/steps below are Cloudflare-only.")
                }
            }
        }

        SectionCard("Prompt") {
            AppTextField(prompt, { prompt = it }, label = "Prompt",
                placeholder = "A red lighthouse on a rock at sunrise", singleLine = false, minLines = 3)
            if (provider == "cloudflare") {
                AppTextField(negative, { negative = it }, label = "Negative prompt (optional)")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        AppTextField(steps, { steps = it }, label = "Steps")
                    }
                    Column(Modifier.weight(1f)) {
                        AppTextField(guidance, { guidance = it }, label = "Guidance")
                    }
                    Column(Modifier.weight(1f)) {
                        AppTextField(seed, { seed = it }, label = "Seed (optional)")
                    }
                }
                AppTextField(size, { size = it }, label = "Size (e.g. 1024 x 1024)")
            }
        }

        PrimaryButton(if (busy) "Generating…" else "Generate image", enabled = !busy) { generate() }

        SectionCard("Generated image") {
            val bmp = resultBitmap
            if (bmp != null) {
                Image(bmp.asImageBitmap(), contentDescription = "Generated image",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp))
                StatusText(resultInfo)
            } else {
                OutputTextBox("The generated image will appear here")
            }
            SecondaryButton("Save image", enabled = resultBytes != null) {
                saveLauncher.launch("generated_image.png")
            }
        }
        StatusText(status)
    }
}
