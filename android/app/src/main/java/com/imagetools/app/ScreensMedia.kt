package com.imagetools.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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

// ---------------------------------------------------------------------------
// Video generation (Cloudflare: none in catalog / OpenCode: async jobs)
// ---------------------------------------------------------------------------

@Composable
fun VideoScreen(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(prefs.get("video_provider", "opencode")) }
    var ocModel by remember { mutableStateOf(prefs.get("video_oc_model", "grok-imagine-video-1.5")) }
    var custModel by remember { mutableStateOf(prefs.get("video_custom_model", "")) }
    var prompt by remember { mutableStateOf("") }
    var videoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var info by remember { mutableStateOf("No video generated yet") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loadingModels by remember { mutableStateOf(false) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        val bytes = videoBytes
        if (uri != null && bytes != null) {
            scope.launch(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                withContext(Dispatchers.Main) { status = "Video saved" }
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
                } else {
                    OcCatalog.models = fetchOcModels(prefs.ocKey)
                    status = "Models loaded"
                    LogStore.log("Loaded ${OcCatalog.models.size} OpenCode models")
                }
            } catch (e: Exception) {
                status = "Could not load models: ${e.message}"
                LogStore.log("Model load failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
            } finally { loadingModels = false }
        }
    }

    fun generate() {
        if (provider == "cloudflare") {
            status = "Cloudflare has no video model in this catalog — switch to OpenCode above."
            return
        }
        if (prompt.isBlank()) { status = "Write a prompt first."; return }
        val customProvider = customProviderFor(prefs, provider)
        val model = when {
            customProvider != null -> custModel.ifBlank { customProvider.models.firstOrNull().orEmpty() }
            else -> ocModel
        }
        if (customProvider == null && prefs.ocKey.isBlank()) {
            status = "Add the OpenCode API key in the Settings tab first."; return
        }
        if (customProvider != null && model.isBlank()) {
            status = "No model configured for ${customProvider.name}. Add model IDs in the Settings tab."; return
        }
        busy = true
        status = "Creating the video job…"
        LogStore.log("Video generation started: provider=$provider model=$model")
        scope.launch {
            try {
                val bytes = if (customProvider != null) {
                    customGenerateVideo(customProvider, model, prompt) { msg -> status = msg }
                } else {
                    ocGenerateVideo(prefs.ocKey, model, prompt, ocInfo(model)) { msg ->
                        status = msg
                    }
                }
                videoBytes = bytes
                info = "${bytes.size} bytes · MP4"
                status = "Video generated — save it below"
                LogStore.log("Video generation finished (${bytes.size} bytes)")
            } catch (e: Exception) {
                status = "Video generation failed: ${e.message}"
                LogStore.log("Video generation failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
            } finally { busy = false }
        }
    }

    ScreenColumn("Generate video", "Text-to-video — OpenCode jobs are created, polled and downloaded here") {
        SectionCard("Provider") {
            ProviderToggle(
                options = providerToggleOptions(
                    prefs, listOf("cloudflare" to "Cloudflare", "opencode" to "OpenCode")),
                selected = provider,
                onSelect = { provider = it; prefs.put("video_provider", it) },
            )
            val custom = customProviderFor(prefs, provider)
            when {
                provider == "cloudflare" -> HintText("No video generation model is available in the Cloudflare category list — Workers AI offers text-to-image only here.")
                custom != null -> {
                    ModelPicker("${custom.name} video model", custModel,
                        { custModel = it; prefs.put("video_custom_model", it) },
                        custom.models, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                    HintText("Uses the OpenAI-compatible Videos API (create + poll). Anthropic-compatible providers have no video endpoint.")
                }
                else -> {
                    ModelPicker("OpenCode video model", ocModel,
                        { ocModel = it; prefs.put("video_oc_model", it) },
                        ocModelsOfType("video").map { it.id },
                        onLoadModels = { loadModels() }, loadingModels = loadingModels)
                    HintText("Paid async jobs: this can take a few minutes. Progress shows below while polling.")
                }
            }
        }
        SectionCard("Prompt") {
            AppTextField(prompt, { prompt = it }, label = "Prompt",
                placeholder = "A paper boat drifts down a rainy street", singleLine = false, minLines = 3)
        }
        PrimaryButton(if (busy) "Generating…" else "Generate video", enabled = !busy) { generate() }
        SectionCard("Generated video") {
            StatusText(info)
            SecondaryButton("Save video", enabled = videoBytes != null) {
                saveLauncher.launch("generated_video.mp4")
            }
        }
        StatusText(status)
    }
}

// ---------------------------------------------------------------------------
// Text to speech (Cloudflare / OpenCode)
// ---------------------------------------------------------------------------

@Composable
fun TtsScreen(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(prefs.get("tts_provider", "cloudflare")) }
    var cfModel by remember { mutableStateOf(prefs.get("tts_cf_model", CF_TTS_MODELS[0])) }
    var ocModel by remember { mutableStateOf(prefs.get("tts_oc_model", "grok-voice-tts-1.0")) }
    var custModel by remember { mutableStateOf(prefs.get("tts_custom_model", "")) }
    var voice by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var audioBytes by remember { mutableStateOf<ByteArray?>(null) }
    var info by remember { mutableStateOf("No audio generated yet") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loadingModels by remember { mutableStateOf(false) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/mpeg")
    ) { uri ->
        val bytes = audioBytes
        if (uri != null && bytes != null) {
            scope.launch(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                withContext(Dispatchers.Main) { status = "Audio saved" }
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
                    status = "Loaded ${fetchCfModels(prefs.cfAccount, prefs.cfToken, "Text-to-Speech").size} Cloudflare models"
                } else {
                    OcCatalog.models = fetchOcModels(prefs.ocKey)
                    status = "Models loaded"
                }
            } catch (e: Exception) {
                status = "Could not load models: ${e.message}"
                LogStore.log("Model load failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
            } finally { loadingModels = false }
        }
    }

    fun generate() {
        if (text.isBlank()) { status = "Write the text you want to speak first."; return }
        busy = true
        status = "Generating speech…"
        val customProvider = customProviderFor(prefs, provider)
        val model = when {
            provider == "cloudflare" -> cfModel
            customProvider != null -> custModel.ifBlank { customProvider.models.firstOrNull().orEmpty() }
            else -> ocModel
        }
        LogStore.log("Text-to-speech started: provider=$provider model=$model")
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    if (customProvider != null) {
                        if (model.isBlank()) throw RuntimeException(
                            "No model configured for ${customProvider.name}. Add model IDs in the Settings tab.")
                        customTts(customProvider, model, text, voice)
                    } else if (provider == "cloudflare") {
                        if (prefs.cfAccount.isBlank() || prefs.cfToken.isBlank()) throw RuntimeException(
                            "Cloudflare Account ID/token missing — add them in the Settings tab.")
                        cfTts(prefs.cfAccount, prefs.cfToken, model, text)
                    } else {
                        if (prefs.ocKey.isBlank()) throw RuntimeException(
                            "OpenCode API key missing — add it in the Settings tab.")
                        ocTts(prefs.ocKey, model, text, voice, ocInfo(model))
                    }
                }
                audioBytes = bytes
                val ext = if (bytes.size > 4 && bytes[3] == 'F'.code.toByte()) "WAV" else "MP3"
                info = "${bytes.size} bytes · $ext"
                status = "Speech generated"
                LogStore.log("Text-to-speech finished")
            } catch (e: Exception) {
                status = "Speech generation failed: ${e.message}"
                LogStore.log("Text-to-speech failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
            } finally { busy = false }
        }
    }

    ScreenColumn("Text to speech", "Turns written text into spoken audio") {
        SectionCard("Provider") {
            ProviderToggle(
                options = providerToggleOptions(
                    prefs, listOf("cloudflare" to "Cloudflare", "opencode" to "OpenCode")),
                selected = provider,
                onSelect = { provider = it; prefs.put("tts_provider", it) },
            )
            val custom = customProviderFor(prefs, provider)
            when {
                provider == "cloudflare" -> ModelPicker("Cloudflare model", cfModel,
                    { cfModel = it; prefs.put("tts_cf_model", it) },
                    CF_TTS_MODELS, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                custom != null -> {
                    ModelPicker("${custom.name} speech model", custModel,
                        { custModel = it; prefs.put("tts_custom_model", it) },
                        custom.models, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                    AppTextField(voice, { voice = it }, label = "Voice (optional, e.g. eve)")
                }
                else -> {
                    ModelPicker("OpenCode speech model", ocModel,
                        { ocModel = it; prefs.put("tts_oc_model", it) },
                        ocModelsOfType("speech").map { it.id },
                        onLoadModels = { loadModels() }, loadingModels = loadingModels)
                    AppTextField(voice, { voice = it }, label = "Voice (optional, e.g. eve)")
                }
            }
        }
        SectionCard("Text to speak") {
            AppTextField(text, { text = it }, label = "Text", singleLine = false, minLines = 4)
        }
        PrimaryButton(if (busy) "Generating…" else "Generate speech", enabled = !busy) { generate() }
        SectionCard("Generated audio") {
            StatusText(info)
            SecondaryButton("Save audio", enabled = audioBytes != null) {
                saveLauncher.launch("speech.mp3")
            }
        }
        StatusText(status)
    }
}

// ---------------------------------------------------------------------------
// Speech to text (Cloudflare / OpenCode)
// ---------------------------------------------------------------------------

@Composable
fun SttScreen(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(prefs.get("stt_provider", "cloudflare")) }
    var cfModel by remember { mutableStateOf(prefs.get("stt_cf_model", CF_STT_MODELS[0])) }
    var ocModel by remember { mutableStateOf(prefs.get("stt_oc_model", "gpt-transcribe")) }
    var custModel by remember { mutableStateOf(prefs.get("stt_custom_model", "")) }
    var audioUri by remember { mutableStateOf<Uri?>(null) }
    var fileLabel by remember { mutableStateOf("No audio selected") }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loadingModels by remember { mutableStateOf(false) }

    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            audioUri = uri
            fileLabel = uri.lastPathSegment?.substringAfterLast('/') ?: "Audio selected"
        }
    }
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(output.toByteArray()) }
                withContext(Dispatchers.Main) { status = "Saved" }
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
                    status = "Loaded ${fetchCfModels(prefs.cfAccount, prefs.cfToken, "Speech-to-Text").size} Cloudflare models"
                } else {
                    OcCatalog.models = fetchOcModels(prefs.ocKey)
                    status = "Models loaded"
                }
            } catch (e: Exception) {
                status = "Could not load models: ${e.message}"
                LogStore.log("Model load failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
            } finally { loadingModels = false }
        }
    }

    fun transcribe() {
        val uri = audioUri
        if (uri == null) { status = "Choose an audio file first."; return }
        busy = true
        status = "Transcribing…"
        val customProvider = customProviderFor(prefs, provider)
        val model = when {
            provider == "cloudflare" -> cfModel
            customProvider != null -> custModel.ifBlank { customProvider.models.firstOrNull().orEmpty() }
            else -> ocModel
        }
        LogStore.log("Speech-to-text started: provider=$provider model=$model")
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.readBytes()
                        ?: throw RuntimeException("Could not read the audio file.")
                    val mime = context.contentResolver.getType(uri) ?: "audio/mpeg"
                    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "audio"
                    if (customProvider != null) {
                        if (model.isBlank()) throw RuntimeException(
                            "No model configured for ${customProvider.name}. Add model IDs in the Settings tab.")
                        customTranscribe(customProvider, model, bytes, name, mime)
                    } else if (provider == "cloudflare") {
                        if (prefs.cfAccount.isBlank() || prefs.cfToken.isBlank()) throw RuntimeException(
                            "Cloudflare Account ID/token missing — add them in the Settings tab.")
                        cfStt(prefs.cfAccount, prefs.cfToken, model, bytes, mime)
                    } else {
                        if (prefs.ocKey.isBlank()) throw RuntimeException(
                            "OpenCode API key missing — add it in the Settings tab.")
                        ocTranscribe(prefs.ocKey, model, bytes, name, mime, ocInfo(model))
                    }
                }
                output = result
                status = "Transcription finished"
                LogStore.log("Speech-to-text finished")
            } catch (e: Exception) {
                status = "Transcription failed: ${e.message}"
                LogStore.log("Speech-to-text failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
            } finally { busy = false }
        }
    }

    ScreenColumn("Speech to text", "Transcribes an audio file into text") {
        SectionCard("Provider") {
            ProviderToggle(
                options = providerToggleOptions(
                    prefs, listOf("cloudflare" to "Cloudflare", "opencode" to "OpenCode")),
                selected = provider,
                onSelect = { provider = it; prefs.put("stt_provider", it) },
            )
            val custom = customProviderFor(prefs, provider)
            when {
                provider == "cloudflare" -> ModelPicker("Cloudflare model", cfModel,
                    { cfModel = it; prefs.put("stt_cf_model", it) },
                    CF_STT_MODELS, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                custom != null -> ModelPicker("${custom.name} transcription model", custModel,
                    { custModel = it; prefs.put("stt_custom_model", it) },
                    custom.models, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                else -> ModelPicker("OpenCode transcription model", ocModel,
                    { ocModel = it; prefs.put("stt_oc_model", it) },
                    ocModelsOfType("transcription").map { it.id },
                    onLoadModels = { loadModels() }, loadingModels = loadingModels)
            }
        }
        SectionCard("Audio file") {
            SecondaryButton("Choose audio", enabled = !busy) {
                pickAudio.launch(arrayOf("audio/*"))
            }
            StatusText(fileLabel)
            HintText("MP3, WAV, M4A, OGG or FLAC. Short clips work best.")
        }
        PrimaryButton(if (busy) "Transcribing…" else "Transcribe", enabled = !busy) { transcribe() }
        SectionCard("Transcription") {
            OutputTextBox(output)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Copy", enabled = output.isNotBlank()) {
                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("transcription", output))
                    status = "Copied"
                }
                SecondaryButton("Save file", enabled = output.isNotBlank()) {
                    saveLauncher.launch("transcription.txt")
                }
            }
        }
        StatusText(status)
    }
}

// ---------------------------------------------------------------------------
// Vision (Cloudflare / OpenCode)
// ---------------------------------------------------------------------------

@Composable
fun VisionScreen(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(prefs.get("vision_provider", "cloudflare")) }
    var cfModel by remember { mutableStateOf(prefs.get("vision_cf_model", CF_VISION_MODELS[0])) }
    var ocModel by remember { mutableStateOf(prefs.get("vision_oc_model", "nemotron-3.5-super-vl-free")) }
    var nvModel by remember { mutableStateOf(prefs.get("vision_nv_model", NVIDIA_VISION_MODELS[0])) }
    var nvModels by remember { mutableStateOf(NVIDIA_VISION_MODELS) }
    var custModel by remember { mutableStateOf(prefs.get("vision_custom_model", "")) }
    var prompt by remember { mutableStateOf("Describe this image.") }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var fileLabel by remember { mutableStateOf("No image selected") }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loadingModels by remember { mutableStateOf(false) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            imageUri = uri
            fileLabel = uri.lastPathSegment?.substringAfterLast('/') ?: "Image selected"
            scope.launch {
                preview = withContext(Dispatchers.IO) {
                    runCatching { decodeBitmapDownscaled(context, uri, 640) }.getOrNull()
                }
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
                } else if (provider == "nvidia") {
                    if (prefs.nvidiaKey.isBlank()) {
                        status = "Enter the NVIDIA key in Settings first."; return@launch
                    }
                    nvModels = fetchNvidiaModels(prefs.nvidiaKey)
                    status = "Loaded ${nvModels.size} NVIDIA vision models"
                    LogStore.log("Loaded ${nvModels.size} NVIDIA vision models")
                } else if (provider == "cloudflare") {
                    if (prefs.cfAccount.isBlank() || prefs.cfToken.isBlank()) {
                        status = "Enter Cloudflare Account ID + token in Settings first."; return@launch
                    }
                    status = "Loaded ${fetchCfModels(prefs.cfAccount, prefs.cfToken, "Image Classification").size} Cloudflare models"
                } else {
                    OcCatalog.models = fetchOcModels(prefs.ocKey)
                    status = "Models loaded"
                }
            } catch (e: Exception) {
                status = "Could not load models: ${e.message}"
                LogStore.log("Model load failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
            } finally { loadingModels = false }
        }
    }

    fun analyze() {
        val uri = imageUri
        if (uri == null) { status = "Choose an image first."; return }
        busy = true
        status = "Analyzing…"
        val customProvider = customProviderFor(prefs, provider)
        val model = when {
            provider == "cloudflare" -> cfModel
            provider == "nvidia" -> nvModel
            customProvider != null -> custModel.ifBlank { customProvider.models.firstOrNull().orEmpty() }
            else -> ocModel
        }
        LogStore.log("Vision analysis started: provider=$provider model=$model")
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val bmp = decodeBitmapDownscaled(context, uri, if (provider == "cloudflare") 512 else 1024)
                    val jpeg = bitmapToBytes(bmp, android.graphics.Bitmap.CompressFormat.JPEG, 88)
                    bmp.recycle()
                    if (customProvider != null) {
                        if (model.isBlank()) throw RuntimeException(
                            "No model configured for ${customProvider.name}. Add model IDs in the Settings tab.")
                        customChat(customProvider, model, prompt.ifBlank { "Describe this image." },
                            imageBytes = jpeg)
                    } else if (provider == "nvidia") {
                        if (prefs.nvidiaKey.isBlank()) throw RuntimeException(
                            "NVIDIA API key missing — add it in the Settings tab.")
                        nvidiaChat(prefs.nvidiaKey, model, prompt.ifBlank { "Describe this image." },
                            imageSource = bytesToDataUrl(jpeg, "image/jpeg"))
                    } else if (provider == "cloudflare") {
                        if (prefs.cfAccount.isBlank() || prefs.cfToken.isBlank()) throw RuntimeException(
                            "Cloudflare Account ID/token missing — add them in the Settings tab.")
                        cfVision(prefs.cfAccount, prefs.cfToken, model, jpeg, prompt.ifBlank { "Describe this image." })
                    } else {
                        if (prefs.ocKey.isBlank()) throw RuntimeException(
                            "OpenCode API key missing — add it in the Settings tab.")
                        val (protocol, baseUrl) = resolveOcChatRoute(ocInfo(model))
                        ocChat(prefs.ocKey, model, prompt.ifBlank { "Describe this image." },
                            imageDataUrl = bytesToDataUrl(jpeg, "image/jpeg"),
                            protocol = protocol, baseUrl = baseUrl)
                    }
                }
                output = result
                status = "Analysis finished"
                LogStore.log("Vision analysis finished")
            } catch (e: Exception) {
                status = "Analysis failed: ${e.message}"
                LogStore.log("Vision analysis failed: ${e.message?.lineSequence()?.firstOrNull()}", "ERROR")
            } finally { busy = false }
        }
    }

    ScreenColumn("Vision", "Classifies or describes an image with a vision model") {
        SectionCard("Provider") {
            ProviderToggle(
                options = providerToggleOptions(
                    prefs,
                    listOf("cloudflare" to "Cloudflare", "opencode" to "OpenCode", "nvidia" to "NVIDIA")),
                selected = provider,
                onSelect = { provider = it; prefs.put("vision_provider", it) },
            )
            val custom = customProviderFor(prefs, provider)
            when {
                provider == "cloudflare" -> ModelPicker("Cloudflare vision model", cfModel,
                    { cfModel = it; prefs.put("vision_cf_model", it) },
                    CF_VISION_MODELS, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                provider == "nvidia" -> ModelPicker("NVIDIA vision model", nvModel,
                    { nvModel = it; prefs.put("vision_nv_model", it) },
                    nvModels, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                custom != null -> {
                    ModelPicker("${custom.name} model", custModel,
                        { custModel = it; prefs.put("vision_custom_model", it) },
                        custom.models, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                    if (custom.models.isEmpty()) {
                        HintText("No models saved for this provider yet — add them in Settings or tap Load models.")
                    }
                }
                else -> ModelPicker("OpenCode vision model", ocModel,
                    { ocModel = it; prefs.put("vision_oc_model", it) },
                    ocVisionIds(), onLoadModels = { loadModels() }, loadingModels = loadingModels)
            }
        }
        SectionCard("Image") {
            SecondaryButton("Choose image", enabled = !busy) {
                pickImage.launch(arrayOf("image/*"))
            }
            StatusText(fileLabel)
            preview?.let { bmp ->
                Image(bmp.asImageBitmap(), contentDescription = "Selected image",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp))
            }
            AppTextField(prompt, { prompt = it }, label = "Prompt")
            if (provider == "cloudflare") {
                HintText("ResNet-50 ignores the prompt and returns labels with scores.")
            }
        }
        PrimaryButton(if (busy) "Analyzing…" else "Analyze image", enabled = !busy) { analyze() }
        SectionCard("Result") {
            OutputTextBox(output)
        }
        StatusText(status)
    }
}
