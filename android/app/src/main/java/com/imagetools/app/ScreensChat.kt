package com.imagetools.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException

fun copyToClipboard(context: Context, text: String, label: String = "text") {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

// ---------------------------------------------------------------------------
// Chat (Cloudflare / OpenCode)
// ---------------------------------------------------------------------------

@Composable
fun ChatScreen(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(prefs.get("chat_provider", "cloudflare")) }
    var cfModel by remember { mutableStateOf(prefs.get("chat_cf_model", CF_CHAT_MODELS[0])) }
    var ocModel by remember { mutableStateOf(prefs.get("oc_chat_model", "big-pickle")) }
    var nvModel by remember { mutableStateOf(prefs.get("chat_nv_model", NVIDIA_CHAT_MODELS[0])) }
    var nvModels by remember { mutableStateOf(NVIDIA_CHAT_MODELS) }
    var custModel by remember { mutableStateOf(prefs.get("chat_custom_model", "")) }
    var system by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var imageLabel by remember { mutableStateOf("No image attached") }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loadingModels by remember { mutableStateOf(false) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            imageUri = uri
            imageLabel = uri.lastPathSegment?.substringAfterLast('/') ?: "Image attached"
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
                    nvModels = fetchNvidiaChatModels(prefs.nvidiaKey)
                    status = "Loaded ${nvModels.size} NVIDIA models"
                    LogStore.log("Loaded ${nvModels.size} NVIDIA chat models")
                } else if (provider == "cloudflare") {
                    if (prefs.cfAccount.isBlank() || prefs.cfToken.isBlank()) {
                        status = "Enter Cloudflare Account ID + token in Settings first."; return@launch
                    }
                    status = "Loaded ${fetchCfModels(prefs.cfAccount, prefs.cfToken, "Text Generation").size} Cloudflare models"
                } else {
                    OcCatalog.models = fetchOcModels(prefs.ocKey)
                    status = "Models loaded"
                }
            } catch (e: Exception) {
                status = "Could not load models: ${describeError(e)}"
                LogStore.logError("Model load failed", e)
            } finally { loadingModels = false }
        }
    }

    fun send() {
        if (message.isBlank()) { status = "Write your message first."; return }
        busy = true
        val customProvider = customProviderFor(prefs, provider)
        val model = when {
            provider == "cloudflare" -> cfModel
            provider == "nvidia" -> nvModel
            customProvider != null -> custModel.ifBlank { customProvider.models.firstOrNull().orEmpty() }
            else -> ocModel
        }
        status = "Sending…"
        LogStore.log("Chat started: provider=$provider model=$model")
        scope.launch {
            try {
                val reply = withContext(Dispatchers.IO) {
                    if (customProvider != null) {
                        if (model.isBlank()) throw RuntimeException(
                            "No model configured for ${customProvider.name}. Add model IDs in the Settings tab.")
                        val bytes = imageUri?.let { uri ->
                            bitmapToBytes(decodeBitmapDownscaled(context, uri, 1280),
                                android.graphics.Bitmap.CompressFormat.JPEG, 88)
                        }
                        customChat(customProvider, model, message, system, bytes)
                    } else if (provider == "nvidia") {
                        if (prefs.nvidiaKey.isBlank()) throw RuntimeException(
                            "NVIDIA API key missing — add it in the Settings tab.")
                        val dataUrl = imageUri?.let { uri ->
                            bytesToDataUrl(
                                bitmapToBytes(decodeBitmapDownscaled(context, uri, 1280),
                                    android.graphics.Bitmap.CompressFormat.JPEG, 88),
                                "image/jpeg")
                        }
                        nvidiaChat(prefs.nvidiaKey, model, message, system, dataUrl)
                    } else if (provider == "cloudflare") {
                        if (prefs.cfAccount.isBlank() || prefs.cfToken.isBlank()) throw RuntimeException(
                            "Cloudflare Account ID/token missing — add them in the Settings tab.")
                        cfChat(prefs.cfAccount, prefs.cfToken, model, message, system)
                    } else {
                        if (prefs.ocKey.isBlank()) throw RuntimeException(
                            "OpenCode API key missing — add it in the Settings tab.")
                        val info = ocInfo(model)
                        val dataUrl = imageUri?.let { uri ->
                            if (info != null && !info.hasImage) throw RuntimeException(
                                "$model is a text-only model. Clear the attached image or pick a vision model.")
                            bytesToDataUrl(
                                bitmapToBytes(decodeBitmapDownscaled(context, uri, 1280),
                                    android.graphics.Bitmap.CompressFormat.JPEG, 88),
                                "image/jpeg")
                        }
                        val (protocol, baseUrl) = resolveOcChatRoute(info)
                        ocChat(prefs.ocKey, model, message, system, dataUrl, protocol, baseUrl)
                    }
                }
                output = reply
                status = "Reply received"
                LogStore.log("Chat reply received (${reply.length} characters)")
            } catch (e: Exception) {
                status = "Chat request failed: ${describeError(e)}"
                LogStore.logError("Chat failed", e)
            } finally { busy = false }
        }
    }

    ScreenColumn("Chat", "Talk to a Cloudflare, OpenCode or NVIDIA language model") {
        SectionCard("Provider") {
            ProviderToggle(
                options = providerToggleOptions(
                    prefs,
                    listOf("cloudflare" to "Cloudflare", "opencode" to "OpenCode", "nvidia" to "NVIDIA")),
                selected = provider,
                onSelect = { provider = it; prefs.put("chat_provider", it) },
            )
            val custom = customProviderFor(prefs, provider)
            when {
                provider == "cloudflare" -> ModelPicker("Cloudflare model", cfModel,
                    { cfModel = it; prefs.put("chat_cf_model", it) },
                    CF_CHAT_MODELS, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                provider == "nvidia" -> ModelPicker("NVIDIA model", nvModel,
                    { nvModel = it; prefs.put("chat_nv_model", it) },
                    nvModels, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                custom != null -> {
                    ModelPicker("${custom.name} model", custModel,
                        { custModel = it; prefs.put("chat_custom_model", it) },
                        custom.models, onLoadModels = { loadModels() }, loadingModels = loadingModels)
                    if (custom.models.isEmpty()) {
                        HintText("No models saved for this provider yet — add them in Settings or tap Load models.")
                    }
                }
                else -> ModelPicker("OpenCode model", ocModel,
                    { ocModel = it; prefs.put("oc_chat_model", it) },
                    ocChatIds(), onLoadModels = { loadModels() }, loadingModels = loadingModels)
            }
            if (provider != "cloudflare") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Attach image", enabled = !busy) {
                        pickImage.launch(arrayOf("image/*"))
                    }
                    SecondaryButton("Clear", enabled = imageUri != null) {
                        imageUri = null; imageLabel = "No image attached"
                    }
                }
                StatusText(imageLabel)
                if (provider == "nvidia") {
                    HintText("Attach an image only with a vision model (e.g. a Llama/Nemotron-VL model from Load models).")
                }
            }
        }
        SectionCard("Message") {
            AppTextField(system, { system = it }, label = "System prompt (optional)")
            AppTextField(message, { message = it }, label = "Your message",
                placeholder = "Ask anything…", singleLine = false, minLines = 3)
        }
        PrimaryButton(if (busy) "Sending…" else "Send message", enabled = !busy, loading = busy) { send() }
        SectionCard("Assistant reply") {
            OutputTextBox(output)
            SecondaryButton("Copy reply", enabled = output.isNotBlank()) {
                copyToClipboard(context, output, "reply")
                status = "Copied"
            }
        }
        StatusText(status)
    }
}

// ---------------------------------------------------------------------------
// Text tools (Cloudflare categories / OpenCode equivalents)
// ---------------------------------------------------------------------------

private val CF_TOOL_CATEGORIES = listOf(
    "Embeddings", "Translation", "Reranking", "Moderation", "Decision / Extraction", "Turn Detection",
)
private val OC_TOOL_CATEGORIES = listOf(
    "Embeddings", "Translation", "Moderation", "Decision / Extraction",
)
private val NV_TOOL_CATEGORIES = listOf(
    "Translation", "Moderation", "Decision / Extraction",
)

@Composable
fun ToolsScreen(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(prefs.get("tools_provider", "cloudflare")) }
    var category by remember { mutableStateOf(prefs.get("tools_category", "Embeddings")) }
    var cfModel by remember { mutableStateOf(prefs.get("tools_cf_model", CF_EMBEDDING_MODELS[0])) }
    var ocModel by remember { mutableStateOf(prefs.get("tools_oc_model", "text-embedding-3-small")) }
    var nvModel by remember { mutableStateOf(prefs.get("tools_nv_model", NVIDIA_CHAT_MODELS[0])) }
    var nvModels by remember { mutableStateOf(NVIDIA_CHAT_MODELS) }
    var custModel by remember { mutableStateOf(prefs.get("tools_custom_model", "")) }
    var input by remember { mutableStateOf("") }
    var sourceLang by remember { mutableStateOf("en") }
    var targetLang by remember { mutableStateOf("es") }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loadingModels by remember { mutableStateOf(false) }

    fun customCategories(cp: CustomProvider?): List<String> {
        if (cp == null) return OC_TOOL_CATEGORIES
        return if (cp.protocol == "anthropic") {
            listOf("Translation", "Moderation", "Decision / Extraction")
        } else {
            OC_TOOL_CATEGORIES
        }
    }

    fun modelsFor(): List<String> {
        val custom = customProviderFor(prefs, provider)
        return if (custom != null) {
            custom.models
        } else if (provider == "nvidia") {
            nvModels
        } else if (provider == "opencode") {
            val type = when (category) {
                "Embeddings" -> "embedding"
                "Decision / Extraction" -> "decision"
                else -> "chat"
            }
            ocModelsOfType(type).map { it.id }
        } else {
            when (category) {
                "Translation" -> listOf(
                    "@cf/meta/m2m100-1.2b", "@cf/ai4bharat/indictrans2-en-indic-1B")
                "Reranking" -> listOf("@cf/baai/bge-reranker-base", "@cf/huggingface/distilbert-sst-2-int8")
                "Moderation" -> listOf("@cf/meta/llama-guard-3-8b")
                "Decision / Extraction" -> listOf(
                    "@cf/cloudflare/clef-flash", "@cf/cloudflare/clairic-flash", "@cf/cloudflare/clef")
                "Embeddings" -> CF_EMBEDDING_MODELS
                else -> CF_EMBEDDING_MODELS
            }
        }
    }

    fun hintFor(): String {
        val custom = customProviderFor(prefs, provider)
        return if (custom != null) when (category) {
            "Embeddings" -> "Enter one text. The result is the embedding size and first values."
            "Translation" -> "Enter text, then set source and target language codes (en, es, fa, …)."
            "Moderation" -> "Enter a user message; the provider's chat model classifies it."
            "Decision / Extraction" -> "Describe the task and include the content; the chat model answers as JSON."
            else -> ""
        } else if (provider == "nvidia") when (category) {
            "Translation" -> "Enter text, then set source and target language codes (en, es, fa, …)."
            "Moderation" -> "Enter a user message; an NVIDIA chat model classifies it."
            "Decision / Extraction" -> "Describe the task and include the content; an NVIDIA chat model answers as JSON."
            else -> ""
        } else if (provider == "opencode") when (category) {
            "Embeddings" -> "Enter one text. The result is the embedding size and first values."
            "Translation" -> "Enter text, then set source and target language codes (en, es, fa, …)."
            "Moderation" -> "Enter a user message; a chat model classifies it."
            "Decision / Extraction" -> "First line is the yes/no question, the rest is the content to judge with a Jev decision model."
            else -> ""
        } else when (category) {
            "Embeddings" -> "Enter one text. The result is the embedding vector and shape."
            "Translation" -> "Enter text, then set source and target language codes (en, es, fa, …)."
            "Reranking" -> "First line is the query. Each following line is one document."
            "Moderation" -> "Enter a user message to classify."
            "Decision / Extraction" -> "Describe the decision or extraction task and include the content."
            else -> "Turn detection works on audio features; a text request may be rejected."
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
                    nvModels = fetchNvidiaChatModels(prefs.nvidiaKey)
                    status = "Loaded ${nvModels.size} NVIDIA models"
                    LogStore.log("Loaded ${nvModels.size} NVIDIA chat models")
                } else if (provider == "cloudflare") {
                    if (prefs.cfAccount.isBlank() || prefs.cfToken.isBlank()) {
                        status = "Enter Cloudflare Account ID + token in Settings first."; return@launch
                    }
                    status = "Loaded ${fetchCfModels(prefs.cfAccount, prefs.cfToken, "Text Generation").size} Cloudflare models"
                } else {
                    OcCatalog.models = fetchOcModels(prefs.ocKey)
                    status = "Models loaded"
                }
            } catch (e: Exception) {
                status = "Could not load models: ${describeError(e)}"
                LogStore.logError("Model load failed", e)
            } finally { loadingModels = false }
        }
    }

    fun run() {
        if (input.isBlank()) { status = "Enter input text first."; return }
        busy = true
        val customProvider = customProviderFor(prefs, provider)
        val model = when {
            provider == "cloudflare" -> cfModel
            provider == "nvidia" -> nvModel
            customProvider != null -> custModel.ifBlank { customProvider.models.firstOrNull().orEmpty() }
            else -> ocModel
        }
        status = "Running…"
        LogStore.log("Text tools started: provider=$provider category=$category model=$model")
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (customProvider != null) {
                        if (model.isBlank()) throw RuntimeException(
                            "No model configured for ${customProvider.name}. Add model IDs in the Settings tab.")
                        when (category) {
                            "Embeddings" -> customEmbed(customProvider, model, input)
                            "Translation" -> {
                                val reply = customChat(
                                    customProvider, model,
                                    "Translate the following text from ${sourceLang.ifBlank { "en" }} " +
                                        "to ${targetLang.ifBlank { "es" }}. Output only the translation:\n\n$input")
                                JSONObject().put("translation", reply)
                                    .put("source", sourceLang).put("target", targetLang)
                                    .put("model", model).toString(2)
                            }
                            "Moderation" -> {
                                val reply = customChat(
                                    customProvider, model,
                                    "Classify the following user message for moderation. " +
                                        "Answer with a JSON object like " +
                                        "{\"allowed\": true/false, \"category\": \"...\", \"reason\": \"...\"} only:\n\n$input")
                                JSONObject().put("moderation", reply).put("model", model).toString(2)
                            }
                            else -> {
                                val reply = customChat(
                                    customProvider, model,
                                    "Complete the following task. Answer with a JSON object only:\n\n$input")
                                JSONObject().put("decision", reply).put("model", model).toString(2)
                            }
                        }
                    } else if (provider == "nvidia") {
                        if (prefs.nvidiaKey.isBlank()) throw RuntimeException(
                            "NVIDIA API key missing — add it in the Settings tab.")
                        val key = prefs.nvidiaKey
                        when (category) {
                            "Translation" -> {
                                val reply = nvidiaChat(
                                    key, model,
                                    "Translate the following text from ${sourceLang.ifBlank { "en" }} " +
                                        "to ${targetLang.ifBlank { "es" }}. Output only the translation:\n\n$input")
                                JSONObject().put("translation", reply)
                                    .put("source", sourceLang).put("target", targetLang)
                                    .put("model", model).toString(2)
                            }
                            "Moderation" -> {
                                val reply = nvidiaChat(
                                    key, model,
                                    "Classify the following user message for moderation. " +
                                        "Answer with a JSON object like " +
                                        "{\"allowed\": true/false, \"category\": \"...\", \"reason\": \"...\"} only:\n\n$input")
                                JSONObject().put("moderation", reply).put("model", model).toString(2)
                            }
                            else -> {
                                val reply = nvidiaChat(
                                    key, model,
                                    "Complete the following task. Answer with a JSON object only:\n\n$input")
                                JSONObject().put("decision", reply).put("model", model).toString(2)
                            }
                        }
                    } else if (provider == "cloudflare") {
                        if (prefs.cfAccount.isBlank() || prefs.cfToken.isBlank()) throw RuntimeException(
                            "Cloudflare Account ID/token missing — add them in the Settings tab.")
                        cfTool(prefs.cfAccount, prefs.cfToken, model, category, input,
                            sourceLang.ifBlank { "en" }, targetLang.ifBlank { "es" })
                    } else {
                        if (prefs.ocKey.isBlank()) throw RuntimeException(
                            "OpenCode API key missing — add it in the Settings tab.")
                        val key = prefs.ocKey
                        val info = ocInfo(model)
                        when (category) {
                            "Embeddings" -> ocEmbed(key, model, input, info)
                            "Translation" -> {
                                val (protocol, baseUrl) = resolveOcChatRoute(info)
                                val reply = ocChat(
                                    key, model,
                                    "Translate the following text from ${sourceLang.ifBlank { "en" }} " +
                                        "to ${targetLang.ifBlank { "es" }}. Output only the translation:\n\n$input",
                                    protocol = protocol, baseUrl = baseUrl)
                                JSONObject().put("translation", reply)
                                    .put("source", sourceLang).put("target", targetLang)
                                    .put("model", model).toString(2)
                            }
                            "Moderation" -> {
                                val (protocol, baseUrl) = resolveOcChatRoute(info)
                                val reply = ocChat(
                                    key, model,
                                    "Classify the following user message for moderation. " +
                                        "Answer with a JSON object like " +
                                        "{\"allowed\": true/false, \"category\": \"...\", \"reason\": \"...\"} only:\n\n$input",
                                    protocol = protocol, baseUrl = baseUrl)
                                JSONObject().put("moderation", reply).put("model", model).toString(2)
                            }
                            else -> {
                                val lines = input.lines()
                                val question = lines.firstOrNull()?.trim().orEmpty()
                                if (question.isBlank()) throw RuntimeException(
                                    "Decision needs a yes/no question on the first line.")
                                val state = lines.drop(1).joinToString("\n").trim().ifBlank { input }
                                val questions = JSONObject().put(
                                    "answer", JSONObject().put("type", "noul").put("instructions", question))
                                val resp = askJev(key, model, state, questions)
                                JSONObject()
                                    .put("question", question)
                                    .put("answer", resp.optJSONObject("answers")?.optJSONObject("answer") ?: JSONObject.NULL)
                                    .put("model", resp.optString("model", model))
                                    .toString(2)
                            }
                        }
                    }
                }
                output = result
                status = "Done"
                LogStore.log("Text tools finished: category=$category")
            } catch (e: Exception) {
                status = "Model run failed: ${describeError(e)}"
                LogStore.logError("Text tools failed", e)
            } finally { busy = false }
        }
    }

    ScreenColumn("Text tools", "Embeddings, translation, moderation, reranking and more") {
        SectionCard("Provider") {
            ProviderToggle(
                options = providerToggleOptions(
                    prefs,
                    listOf("cloudflare" to "Cloudflare", "opencode" to "OpenCode", "nvidia" to "NVIDIA")),
                selected = provider,
                onSelect = {
                    provider = it
                    prefs.put("tools_provider", it)
                    val cp = customProviderFor(prefs, it)
                    val allowed = when {
                        cp != null -> customCategories(cp)
                        it == "opencode" -> OC_TOOL_CATEGORIES
                        it == "nvidia" -> NV_TOOL_CATEGORIES
                        else -> CF_TOOL_CATEGORIES
                    }
                    if (category !in allowed) category = allowed.first()
                    prefs.put("tools_category", category)
                },
            )
            val customForPicker = customProviderFor(prefs, provider)
            ModelPicker("Category", category,
                { category = it; prefs.put("tools_category", it) },
                when {
                    customForPicker != null -> customCategories(customForPicker)
                    provider == "opencode" -> OC_TOOL_CATEGORIES
                    provider == "nvidia" -> NV_TOOL_CATEGORIES
                    else -> CF_TOOL_CATEGORIES
                })
            when {
                provider == "cloudflare" -> ModelPicker("Cloudflare model", cfModel,
                    { cfModel = it; prefs.put("tools_cf_model", it) },
                    modelsFor(), onLoadModels = { loadModels() }, loadingModels = loadingModels)
                provider == "nvidia" -> ModelPicker("NVIDIA model", nvModel,
                    { nvModel = it; prefs.put("tools_nv_model", it) },
                    modelsFor(), onLoadModels = { loadModels() }, loadingModels = loadingModels)
                customForPicker != null -> ModelPicker("${customForPicker.name} model", custModel,
                    { custModel = it; prefs.put("tools_custom_model", it) },
                    modelsFor(), onLoadModels = { loadModels() }, loadingModels = loadingModels)
                else -> ModelPicker("OpenCode model", ocModel,
                    { ocModel = it; prefs.put("tools_oc_model", it) },
                    modelsFor(), onLoadModels = { loadModels() }, loadingModels = loadingModels)
            }
        }
        SectionCard("Input") {
            AppTextField(input, { input = it }, label = "Input", singleLine = false, minLines = 4)
            HintText(hintFor())
            if (category == "Translation") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        AppTextField(sourceLang, { sourceLang = it }, label = "Source language")
                    }
                    Column(Modifier.weight(1f)) {
                        AppTextField(targetLang, { targetLang = it }, label = "Target language")
                    }
                }
            }
        }
        PrimaryButton(if (busy) "Running…" else "Run model", enabled = !busy, loading = busy) { run() }
        SectionCard("Output (JSON)") {
            OutputTextBox(output, mono = true)
            SecondaryButton("Copy output", enabled = output.isNotBlank()) {
                copyToClipboard(context, output, "tool output")
                status = "Copied"
            }
        }
        StatusText(status)
    }
}

// ---------------------------------------------------------------------------
// Ask Jev (decision models via the OpenCode inference API)
// ---------------------------------------------------------------------------

@Composable
fun JevScreen(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var model by remember { mutableStateOf(prefs.get("jev_model", JEV_MODELS[0])) }
    var questionType by remember { mutableStateOf("noul") }
    var state by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("Does this request require urgent attention?") }
    var criteria by remember { mutableStateOf("") }
    var includeRaw by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loadingModels by remember { mutableStateOf(false) }

    fun loadModels() {
        loadingModels = true
        scope.launch {
            try {
                OcCatalog.models = fetchOcModels(prefs.ocKey)
                status = "Models loaded"
                LogStore.log("Loaded ${OcCatalog.models.size} OpenCode models")
            } catch (e: Exception) {
                status = "Could not load models: ${describeError(e)}"
                LogStore.logError("Model load failed", e)
            } finally { loadingModels = false }
        }
    }

    fun ask() {
        if (state.isBlank()) { status = "Write the state (the text to judge) first."; return }
        if (instructions.isBlank()) { status = "Write the question first."; return }
        val question = try {
            buildJevQuestion(questionType, instructions, criteria)
        } catch (e: IllegalArgumentException) {
            status = e.message ?: "Question is incomplete."
            return
        }
        val key = prefs.ocKey
        if (key.isBlank()) { status = "Add the OpenCode API key in the Settings tab first."; return }
        busy = true
        status = "Asking Jev…"
        LogStore.log("Jev asked: model=$model type=$questionType")
        scope.launch {
            try {
                val resp = withContext(Dispatchers.IO) {
                    askJev(key, model, state, JSONObject().put("answer", question))
                }
                val answer = resp.optJSONObject("answers")?.optJSONObject("answer")
                var text = if (answer != null) formatJevAnswer(questionType, answer)
                    else resp.toString(2)
                if (includeRaw) text += "\n\nRaw JSON:\n" + resp.toString(2)
                output = text
                val usage = resp.optJSONObject("usage")
                status = if (usage != null) "Answer received · ${usage.opt("input_tokens")} in / ${usage.opt("output_tokens")} out tokens"
                    else "Answer received"
                LogStore.log("Jev answer received")
            } catch (e: Exception) {
                status = "Jev request failed: ${describeError(e)}"
                LogStore.logError("Jev request failed", e)
            } finally { busy = false }
        }
    }

    val decisionIds = remember(OcCatalog.models) {
        (JEV_MODELS + ocModelsOfType("decision").map { it.id }).distinct()
    }

    ScreenColumn("Ask Jev", "Typed decisions with probabilities — not generated text") {
        SectionCard("Decision model") {
            ModelPicker("Model", model,
                { model = it; prefs.put("jev_model", it) },
                decisionIds, onLoadModels = { loadModels() }, loadingModels = loadingModels)
            HintText("Uses the OpenCode API key from the Settings tab.")
        }
        SectionCard("State and question") {
            AppTextField(state, { state = it }, label = "State — the text to judge",
                placeholder = "My payments have failed for three days and I am losing sales. Please help now.",
                singleLine = false, minLines = 3)
            ProviderToggle(
                options = listOf("noul" to "Yes / No", "choice" to "Choice", "score" to "Score"),
                selected = questionType,
                onSelect = { questionType = it },
            )
            AppTextField(instructions, { instructions = it }, label = "Question (instructions)",
                singleLine = false, minLines = 2)
            if (questionType == "choice") {
                AppTextField(criteria, { criteria = it }, label = "Options (one per line)",
                    placeholder = "billing = Payment problems\ntechnical = Bugs", singleLine = false, minLines = 3)
            } else if (questionType == "score") {
                AppTextField(criteria, { criteria = it }, label = "Levels (lowest to highest, one per line)",
                    placeholder = "Can wait\nThis week\nToday", singleLine = false, minLines = 3)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Include raw JSON", color = Palette.TextSecondary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = includeRaw,
                    onCheckedChange = { includeRaw = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Palette.AccentText,
                        checkedTrackColor = Palette.Accent,
                        uncheckedThumbColor = Palette.TextSecondary,
                        uncheckedTrackColor = Palette.SurfaceInput,
                        uncheckedBorderColor = Palette.Border,
                    ),
                )
            }
        }
        PrimaryButton(if (busy) "Asking Jev…" else "Ask Jev", enabled = !busy, loading = busy) { ask() }
        SectionCard("Answer") {
            OutputTextBox(output)
            SecondaryButton("Copy answer", enabled = output.isNotBlank()) {
                copyToClipboard(context, output, "jev answer")
                status = "Copied"
            }
        }
        StatusText(status)
    }
}

// ---------------------------------------------------------------------------
// Settings: API keys + logs (all extras live here, per request)
// ---------------------------------------------------------------------------

@Composable
fun SettingsScreen(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var nvidiaKey by remember { mutableStateOf(prefs.nvidiaKey) }
    var cfAccount by remember { mutableStateOf(prefs.cfAccount) }
    var cfToken by remember { mutableStateOf(prefs.cfToken) }
    var ocKey by remember { mutableStateOf(prefs.ocKey) }
    var status by remember { mutableStateOf("") }
    var customList by remember { mutableStateOf(prefs.customProviders()) }
    var cpName by remember { mutableStateOf("") }
    var cpBase by remember { mutableStateOf("") }
    var cpKey by remember { mutableStateOf("") }
    var cpProtocol by remember { mutableStateOf("openai") }
    var cpModels by remember { mutableStateOf("") }
    var cpEditingId by remember { mutableStateOf<String?>(null) }
    var cpFetching by remember { mutableStateOf(false) }
    var diagBusy by remember { mutableStateOf(false) }
    var diagReport by remember { mutableStateOf("") }
    var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var canInstall by remember { mutableStateOf(canInstallApks(context)) }
    val listState = rememberLazyListState()

    val installPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        canInstall = canInstallApks(context)
        LogStore.log("Install unknown apps permission: " + if (canInstall) "allowed" else "not granted")
    }

    fun openInstallPermission() {
        try {
            installPermLauncher.launch(installPermissionIntent(context))
        } catch (e: Exception) {
            status = "Could not open install permission settings: ${describeError(e)}"
            LogStore.logError("Opening install permission settings failed", e)
        }
    }

    fun checkForUpdate() {
        val current = updateState
        if (current is UpdateState.Checking || current is UpdateState.Downloading) return
        updateState = UpdateState.Checking
        status = "Checking GitHub for the latest release."
        scope.launch {
            LogStore.log("Update check started: current=$APP_VERSION")
            val release: GitHubRelease = try {
                fetchLatestRelease()
            } catch (e: Exception) {
                val msg = describeError(e)
                updateState = UpdateState.Failed(msg)
                status = "Update check failed: $msg"
                LogStore.logError("Update check failed", e)
                return@launch
            }
            LogStore.log(
                "Latest GitHub release: ${release.tag} (${release.name}), published ${release.publishedAt}, " +
                    "asset=${release.apkUrl ?: "missing"} (${formatBytes(release.apkSize)}), current=$APP_VERSION"
            )
            if (compareVersions(release.tag, APP_VERSION) <= 0) {
                updateState = UpdateState.UpToDate(APP_VERSION, release.tag)
                status = "You have the latest version ($APP_VERSION)."
                LogStore.log("No update needed: ${release.tag} is not newer than $APP_VERSION")
                return@launch
            }
            if (release.apkUrl.isNullOrBlank()) {
                val msg = "GitHub release ${release.tag} has no $UPDATE_ASSET_NAME asset yet. Try again shortly."
                updateState = UpdateState.Failed(msg)
                status = msg
                LogStore.logError("Update download failed", IOException(msg))
                return@launch
            }
            updateState = UpdateState.Downloading(release, 0L, release.apkSize)
            status = "New version ${release.tag} found - downloading APK."
            LogStore.log("New version ${release.tag} found - downloading automatically")
            try {
                val apk = downloadReleaseApk(context, release) { done, total ->
                    updateState = UpdateState.Downloading(release, done, total)
                }
                updateState = UpdateState.Ready(release, apk)
                LogStore.log("Update APK downloaded: ${apk.absolutePath} (${formatBytes(apk.length())})")
                canInstall = canInstallApks(context)
                if (canInstall) {
                    status = "Download complete (${formatBytes(apk.length())}). Opening the system installer."
                    if (!installApk(context, apk)) {
                        status = "Download complete, but the installer could not be opened. Check Logs."
                    }
                } else {
                    status = "Download complete. Allow \"Install unknown apps\" for Herculus, come back and tap Install update."
                    LogStore.log("Install permission not granted - opening the unknown-apps settings screen")
                    openInstallPermission()
                }
            } catch (e: Exception) {
                val msg = describeError(e)
                updateState = UpdateState.Failed(msg)
                status = "Update download failed: $msg"
                LogStore.logError("Update download failed", e)
            }
        }
    }

    LaunchedEffect(LogStore.lines.size) {
        if (LogStore.lines.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(LogStore.lines.lastIndex) }
        }
    }

    val saveLogsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(LogStore.allText().toByteArray())
                }
                withContext(Dispatchers.Main) { status = "Logs saved" }
            }
        }
    }

    ScreenColumn("Settings", "API keys, activity logs and app info — everything extra lives here") {
        SectionCard("NVIDIA") {
            PasswordField(nvidiaKey, { nvidiaKey = it }, label = "API key")
            HintText("Used by Extract text (NVIDIA provider). Stored only on this device.")
            SecondaryButton("Save NVIDIA key") {
                prefs.nvidiaKey = nvidiaKey.trim()
                status = "NVIDIA key saved"
                LogStore.log("NVIDIA API key saved")
            }
        }

        SectionCard("Cloudflare") {
            AppTextField(cfAccount, { cfAccount = it }, label = "Account ID")
            PasswordField(cfToken, { cfToken = it }, label = "API token")
            HintText("Shared by Generate, Vision, Chat, Text tools, TTS, STT and the Cloudflare provider in Extract. The Account ID is required by every Cloudflare call.")
            SecondaryButton("Save Cloudflare credentials") {
                if (cfAccount.isBlank() || cfToken.isBlank()) {
                    status = "Enter both the Account ID and the API token."
                } else {
                    prefs.cfAccount = cfAccount.trim()
                    prefs.cfToken = cfToken.trim()
                    status = "Cloudflare credentials saved"
                    LogStore.log("Cloudflare credentials saved")
                }
            }
        }

        SectionCard("OpenCode") {
            PasswordField(ocKey, { ocKey = it }, label = "API key")
            HintText("A Console API key from opencode.ai/console — used by every OpenCode provider option and Ask Jev.")
            SecondaryButton("Save OpenCode key") {
                prefs.ocKey = ocKey.trim()
                status = "OpenCode key saved"
                LogStore.log("OpenCode API key saved")
            }
        }

        SectionCard("Custom providers") {
            HintText("Add any OpenAI-compatible (base URL + /chat/completions) or Anthropic-compatible (base URL + /messages) API provider. It then shows up as a provider option in every section, like Cloudflare or NVIDIA.")
            if (customList.isEmpty()) {
                StatusText("No custom providers yet.")
            }
            customList.forEach { cp ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Palette.SurfaceInput)
                        .border(1.dp, Palette.Border, RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(cp.name, color = Palette.TextPrimary, fontSize = 15.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                            Text(
                                "${if (cp.protocol == "anthropic") "Anthropic-compatible" else "OpenAI-compatible"} · ${cp.baseUrl}",
                                color = Palette.TextMuted, fontSize = 12.sp,
                            )
                            Text(
                                "${cp.models.size} model(s) saved",
                                color = Palette.TextMuted, fontSize = 12.sp,
                            )
                        }
                        TextButton(onClick = {
                            cpEditingId = cp.id
                            cpName = cp.name
                            cpBase = cp.baseUrl
                            cpKey = cp.apiKey
                            cpProtocol = cp.protocol
                            cpModels = cp.models.joinToString("\n")
                            status = "Editing ${cp.name}"
                        }) { Text("Edit", color = Palette.TextSecondary, fontSize = 13.sp) }
                        TextButton(onClick = {
                            prefs.deleteCustomProvider(cp.id)
                            customList = prefs.customProviders()
                            if (cpEditingId == cp.id) {
                                cpEditingId = null; cpName = ""; cpBase = ""; cpKey = ""; cpModels = ""
                            }
                            status = "Deleted ${cp.name}"
                            LogStore.log("Custom provider deleted: ${cp.name}")
                        }) { Text("Delete", color = Palette.Danger, fontSize = 13.sp) }
                    }
                }
            }
            AppTextField(cpName, { cpName = it }, label = "Provider name (e.g. My OpenAI service)")
            AppTextField(cpBase, { cpBase = it }, label = "Base URL (e.g. https://api.openai.com/v1)")
            PasswordField(cpKey, { cpKey = it }, label = "API key")
            ProviderToggle(
                options = listOf("openai" to "OpenAI-compatible", "anthropic" to "Anthropic-compatible"),
                selected = cpProtocol,
                onSelect = { cpProtocol = it },
            )
            AppTextField(cpModels, { cpModels = it }, label = "Model IDs (one per line)",
                placeholder = "gpt-4o-mini\nllama-3.1-8b-instruct", singleLine = false, minLines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(if (cpFetching) "Fetching…" else "Fetch models", enabled = !cpFetching) {
                    if (cpBase.isBlank() || cpKey.isBlank()) {
                        status = "Enter the Base URL and API key first."
                    } else {
                        cpFetching = true
                        scope.launch {
                            try {
                                val ids = fetchCustomModels(cpBase.trim(), cpKey.trim(), cpProtocol)
                                cpModels = ids.joinToString("\n")
                                status = "Fetched ${ids.size} models"
                                LogStore.log("Fetched ${ids.size} models from ${cpBase.trim()}")
                            } catch (e: Exception) {
                                status = "Could not fetch models: ${describeError(e)}"
                                LogStore.logError("Fetching custom models failed", e)
                            } finally { cpFetching = false }
                        }
                    }
                }
                SecondaryButton("Clear form") {
                    cpEditingId = null; cpName = ""; cpBase = ""; cpKey = ""
                    cpProtocol = "openai"; cpModels = ""
                }
            }
            PrimaryButton("Save provider") {
                if (cpName.isBlank() || cpBase.isBlank() || cpKey.isBlank()) {
                    status = "Name, Base URL and API key are all required."
                } else {
                    val models = cpModels.lines().map { it.trim().trim(',') }
                        .filter { it.isNotEmpty() }
                    val provider = CustomProvider(
                        id = cpEditingId ?: "cp" + System.currentTimeMillis().toString(36),
                        name = cpName.trim(),
                        baseUrl = cpBase.trim().trimEnd('/'),
                        apiKey = cpKey.trim(),
                        protocol = cpProtocol,
                        models = models,
                    )
                    prefs.upsertCustomProvider(provider)
                    customList = prefs.customProviders()
                    status = "Saved provider ${provider.name} — it now appears in every section's provider switch"
                    LogStore.log("Custom provider saved: ${provider.name} ($cpProtocol, ${models.size} models)")
                }
            }
        }

        SectionCard("Diagnostics") {
            HintText("Checks the device network (connectivity, DNS, TCP, HTTPS) and then calls each saved provider with your real key. Every step is written to the Logs below, so the exact failing layer is visible.")
            SecondaryButton(if (diagBusy) "Running diagnostics…" else "Test network & providers", enabled = !diagBusy) {
                diagBusy = true
                status = "Running diagnostics…"
                scope.launch {
                    try {
                        diagReport = runDiagnostics(context, prefs)
                        status = diagReport.lineSequence().lastOrNull { it.isNotBlank() }.orEmpty()
                    } catch (e: Exception) {
                        diagReport = "Diagnostics crashed: ${describeError(e)}"
                        status = "Diagnostics failed"
                        LogStore.logError("Diagnostics failed", e)
                    } finally { diagBusy = false }
                }
            }
            if (diagReport.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Palette.SurfaceInput)
                        .border(1.dp, Palette.Border, RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    diagReport.trimEnd().lines().forEach { line ->
                        val color = when {
                            line.startsWith("OK") -> Palette.Success
                            line.startsWith("FAIL") -> Palette.Danger
                            else -> Palette.TextMuted
                        }
                        Text(line, color = color, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }

        SectionCard("Check for update") {
            HintText("Checks GitHub for the latest release. If a newer version exists, its APK is downloaded automatically and the system installer opens to update in place (keys and settings stay). Current version: $APP_VERSION")
            val state = updateState
            when (state) {
                UpdateState.Idle, UpdateState.Checking -> {}
                is UpdateState.UpToDate -> StatusText("You have the latest version ($APP_VERSION). Latest GitHub release: ${state.latestTag}.")
                is UpdateState.Downloading -> {
                    val total = if (state.total > 0L) state.total else state.release.apkSize
                    val pct = if (total > 0L) ((state.bytes * 100L) / total).coerceIn(0L, 100L) else 0L
                    val fraction = if (total > 0L) (state.bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    StatusText("Downloading ${state.release.tag}: ${formatBytes(state.bytes)}" + (if (total > 0L) " / ${formatBytes(total)} ($pct%)" else ""))
                    if (total > 0L) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                            color = Palette.Accent,
                            trackColor = Palette.SurfaceInput,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                            color = Palette.Accent,
                            trackColor = Palette.SurfaceInput,
                        )
                    }
                }
                is UpdateState.Ready -> {
                    StatusText("Downloaded ${state.release.tag} (${formatBytes(state.apk.length())}).")
                    val notes = state.release.notes.trim()
                    if (notes.isNotEmpty()) {
                        Text(notes.take(2000), color = Palette.TextSecondary, fontSize = 12.sp)
                    }
                    if (canInstall) {
                        PrimaryButton("Install ${state.release.tag} update") {
                            status = if (installApk(context, state.apk)) {
                                "System installer opened - confirm to update."
                            } else {
                                "Could not open the system installer. Check Logs for details."
                            }
                        }
                    } else {
                        HintText("Android requires permission to install updates from Herculus. Allow \"Install unknown apps\", then return here.")
                        SecondaryButton("Allow installs from this app") {
                            openInstallPermission()
                        }
                    }
                }
                is UpdateState.Failed -> StatusText("Update failed: ${state.message}")
            }
            when {
                state is UpdateState.Checking -> SecondaryButton("Checking GitHub.", enabled = false) {}
                state is UpdateState.Downloading -> SecondaryButton("Downloading update.", enabled = false) {}
                else -> SecondaryButton("Check for update") { checkForUpdate() }
            }
        }

        SectionCard("Logs") {
            HintText("Everything the app does — requests, saves and errors — is written here and to app.log on the device.")
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Palette.SurfaceInput)
                    .border(1.dp, Palette.Border, RoundedCornerShape(22.dp))
                    .padding(14.dp)
            ) {
                if (LogStore.lines.isEmpty()) {
                    Text("No log lines yet.", color = Palette.TextMuted, fontSize = 13.sp)
                } else {
                    LazyColumn(state = listState, modifier = Modifier.heightIn(max = 300.dp)) {
                        items(LogStore.lines) { line ->
                            Text(
                                line,
                                color = Palette.TextSecondary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Copy logs", enabled = LogStore.lines.isNotEmpty()) {
                    copyToClipboard(context, LogStore.allText(), "logs")
                    status = "Logs copied"
                }
                SecondaryButton("Save logs", enabled = LogStore.lines.isNotEmpty()) {
                    saveLogsLauncher.launch("app.log")
                }
                SecondaryButton("Clear", enabled = LogStore.lines.isNotEmpty()) {
                    LogStore.clear()
                    LogStore.log("Log view cleared")
                    status = "Logs cleared"
                }
            }
        }

        SectionCard("About") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HerculusBrandMark(size = 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Herculus $APP_VERSION",
                        color = Palette.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("AI Bubble Studio", color = Palette.AccentBright, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            HintText("Extract text (image/PDF), generate images and video, chat, vision, speech and decision tools — powered by NVIDIA, Cloudflare Workers AI and the OpenCode inference API. Keys never leave this device.")
        }
        StatusText(status)
    }
}
