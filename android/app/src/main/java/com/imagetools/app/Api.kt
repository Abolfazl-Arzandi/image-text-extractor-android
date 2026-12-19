package com.imagetools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

const val OCR_PROMPT =
    "Extract ALL text visible in this image exactly as written. Preserve line breaks " +
    "and reading order as much as possible. Output ONLY the extracted text — no " +
    "explanation, no translation, no summary, no extra commentary. If there is no " +
    "text in the image, output exactly: [No text found]"

/** Records every HTTP attempt (method, URL, status, timing, error body) in
 *  the Settings log, so a request that never reaches the server still leaves
 *  a trace with the exact exception. Secrets in headers are never logged. */
private val traceInterceptor = okhttp3.Interceptor { chain ->
    val req = chain.request()
    val started = System.nanoTime()
    try {
        val resp = chain.proceed(req)
        val ms = (System.nanoTime() - started) / 1_000_000
        val auth = if (req.header("Authorization") != null || req.header("x-api-key") != null) " [auth]" else ""
        LogStore.log("HTTP ${req.method} ${req.url}$auth -> ${resp.code} ${resp.message} ($ms ms)")
        if (!resp.isSuccessful) {
            val snippet = try {
                resp.peekBody(4096).string().replace(Regex("\\s+"), " ").take(900)
            } catch (_: Exception) { "" }
            LogStore.log("HTTP error body: $snippet", "WARN")
        }
        resp
    } catch (e: IOException) {
        val ms = (System.nanoTime() - started) / 1_000_000
        LogStore.log("HTTP ${req.method} ${req.url} FAILED after $ms ms: ${describeError(e)}", "ERROR")
        throw e
    }
}

// HTTP/1.1 is forced deliberately: OkHttp's HTTP/2 upgrade/negotiation is a
// common cause of connections dying behind VPNs, carrier NATs and middleboxes,
// while every API the app talks to also serves plain HTTP/1.1.
internal val http = OkHttpClient.Builder()
    .addInterceptor(traceInterceptor)
    .protocols(listOf(Protocol.HTTP_1_1))
    .connectTimeout(30, TimeUnit.SECONDS)
    .readTimeout(300, TimeUnit.SECONDS)
    .writeTimeout(120, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .build()

private fun JSONObject.body() = toString().toRequestBody("application/json".toMediaType())

private fun errorDetail(resp: okhttp3.Response): String {
    val text = resp.body?.string().orEmpty()
    if (text.isBlank()) return "(empty response body)"
    return try {
        val json = JSONObject(text)
        val err = json.optJSONObject("error")
        err?.optString("message")?.ifBlank { null }
            ?: err?.optString("type")?.ifBlank { null }
            ?: json.optString("message").ifBlank { null }
            ?: json.optJSONArray("errors")?.let { arr ->
                (0 until arr.length()).mapNotNull {
                    arr.optJSONObject(it)?.optString("message")?.ifBlank { null }
                }.joinToString("; ").ifBlank { null }
            }
            ?: text.take(1000)
    } catch (_: Exception) {
        text.take(1000)
    }
}

private fun fail(resp: okhttp3.Response, provider: String): Nothing {
    val detail = errorDetail(resp)
    val request = resp.request
    val hint = when (resp.code) {
        401, 403 -> "\n\nCheck the API key in the Settings tab, and that the model is enabled for your account."
        404 -> "\n\nCheck the model ID (or the Base URL for a custom provider)."
        429 -> "\n\nRate limit or quota reached — wait a moment or check your plan/billing."
        else -> ""
    }
    throw RuntimeException(
        "$provider error (${resp.code} ${resp.message}) from ${request.method} ${request.url}:\n$detail$hint"
    )
}

// ---------------------------------------------------------------------------
// Model catalogues (built-in fallbacks, refreshed by the Load buttons)
// ---------------------------------------------------------------------------

data class OcModel(
    val id: String,
    val name: String,
    val type: String,
    val price: String,
    val context: String,
    val inputs: String,
    val protocol: String,
    val baseUrl: String,
    val hasImage: Boolean,
)

const val OC_OPENAI_BASE = "https://opencode.ai/inference/openai/v1"

val NVIDIA_VISION_MODELS = listOf(
    "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning",
    "microsoft/phi-3.5-vision-instruct",
    "llava-hf/llava-1.5-13b-hf",
)
const val NVIDIA_DEFAULT_MODEL = "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning"

val CF_IMAGE_MODELS = listOf(
    "@cf/black-forest-labs/flux-1-schnell",
    "@cf/black-forest-labs/flux-2-klein-4b",
    "@cf/black-forest-labs/flux-2-klein-9b",
    "@cf/black-forest-labs/flux-2-dev",
    "@cf/leonardo/phoenix-1.0",
)
val CF_VISION_MODELS = listOf(
    "@cf/meta/llama-3.2-11b-vision-instruct",
    "@cf/meta/llama-4-scout-17b-16e-instruct",
    "@cf/moondream/moondream3.1-9B-A2B",
    "@cf/microsoft/resnet-50",
)
val CF_CHAT_MODELS = listOf(
    "@cf/meta/llama-3.1-8b-instruct",
    "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
    "@cf/qwen/qwen3-30b-a3b-fp8",
    "@cf/deepseek-ai/deepseek-r1-distill-qwen-32b",
)
val CF_TTS_MODELS = listOf("@cf/deepgram/aura-1", "@cf/deepgram/aura-2-en")
val CF_STT_MODELS = listOf(
    "@cf/openai/whisper", "@cf/openai/whisper-large-v3-turbo", "@cf/deepgram/nova-3",
)
val CF_EMBEDDING_MODELS = listOf(
    "@cf/baai/bge-m3", "@cf/qwen/qwen3-embedding-0.6b", "@cf/google/embeddinggemma-2",
)

private fun ocCurated(
    id: String, type: String, protocol: String, base: String,
    hasImage: Boolean = false, price: String = "—", context: String = "—", inputs: String = "Text",
) = OcModel(id, id, type, price, context, inputs, protocol, base, hasImage)

val OC_CURATED_MODELS: List<OcModel> = listOf(
    // Free chat models (the enabled list from the OpenCode console)
    *listOf(
        ocCurated("big-pickle", "chat", "chat-completions", OC_OPENAI_BASE, price = "Free", context = "200,000"),
        ocCurated("deepseek-v4.1-flash-free", "chat", "chat-completions", OC_OPENAI_BASE, true, "Free", "200,000", "Text, Image"),
        ocCurated("flint-v1.1-free", "chat", "chat-completions", OC_OPENAI_BASE, price = "Free", context = "262,144"),
        ocCurated("hy4-flash-free", "chat", "chat-completions", OC_OPENAI_BASE, true, "Free", "1,048,576", "Text, Image"),
        ocCurated("iceman-free", "chat", "chat-completions", OC_OPENAI_BASE, price = "Free", context = "262,144"),
        ocCurated("mimo-v2.6-flash-free", "chat", "chat-completions", OC_OPENAI_BASE, true, "Free", "200,000", "Text, Image, Audio, Video"),
        ocCurated("muse-ember-1.1-free", "chat", "responses", OC_OPENAI_BASE, true, "Free", "1,048,576", "Text, Image, PDF"),
        ocCurated("nemotron-3.5-lightning-free", "chat", "chat-completions", OC_OPENAI_BASE, price = "Free", context = "262,144"),
        ocCurated("nemotron-3.5-super-vl-free", "chat", "chat-completions", OC_OPENAI_BASE, true, "Free", "1,048,576", "Text, Image"),
        ocCurated("subq-savant-1.4-free", "chat", "responses", OC_OPENAI_BASE, true, "Free", "4,194,304", "Text, Image, PDF"),
    ).toTypedArray(),
    ocCurated("jev-1.13-free", "decision", "systemone", "https://opencode.ai/inference/systemone/v1", true, "Free", "64,000", "Text, Image"),
    ocCurated("jev-1.16", "decision", "systemone", "https://opencode.ai/inference/systemone/v1", true),
    ocCurated("jev-1.14", "decision", "systemone", "https://opencode.ai/inference/systemone/v1", true),
    // Image
    ocCurated("gpt-image-2.5-sunburst", "image", "images", OC_OPENAI_BASE, true, inputs = "Text, Image"),
    ocCurated("muse-image-2.0", "image", "images", OC_OPENAI_BASE, true, inputs = "Text, Image"),
    ocCurated("gemini-nano-banana-3", "image", "images", "https://opencode.ai/inference/google/v1beta", true, inputs = "Text, Image"),
    ocCurated("gemini-nano-banana-2.1", "image", "images", "https://opencode.ai/inference/google/v1beta", true, inputs = "Text, Image"),
    ocCurated("grok-imagine-image-2.0", "image", "images", "https://opencode.ai/inference/xai/v1", true, inputs = "Text, Image"),
    ocCurated("seedream-5.5", "image", "images", "https://opencode.ai/inference/openrouter/api/v1", true, inputs = "Text, Image"),
    // Video
    ocCurated("grok-imagine-video-1.5", "video", "videos", "https://opencode.ai/inference/xai/v1", true, inputs = "Text, Image"),
    ocCurated("grok-imagine-video-1.5-lite", "video", "videos", "https://opencode.ai/inference/xai/v1", true, inputs = "Text, Image"),
    ocCurated("veo-3.1", "video", "videos", "https://opencode.ai/inference/openrouter/api/v1", true, inputs = "Text, Image"),
    ocCurated("seedance-2.5", "video", "videos", "https://opencode.ai/inference/openrouter/api/v1", true, inputs = "Text, Image, Video, Audio"),
    ocCurated("gemini-omni-1.2-flash", "video", "videos", "https://opencode.ai/inference/google/v1beta", true, inputs = "Text, Image, Video"),
    // Speech / transcription / embeddings
    ocCurated("grok-voice-tts-1.0", "speech", "speech", OC_OPENAI_BASE),
    ocCurated("kokoro-82m", "speech", "speech", OC_OPENAI_BASE),
    ocCurated("voxtral-tts-3", "speech", "speech", OC_OPENAI_BASE),
    ocCurated("gpt-transcribe", "transcription", "transcriptions", OC_OPENAI_BASE, inputs = "Audio"),
    ocCurated("gemini-transcribe-1", "transcription", "transcriptions", OC_OPENAI_BASE, inputs = "Audio"),
    ocCurated("whisper-large-v3-turbo", "transcription", "transcriptions", OC_OPENAI_BASE, inputs = "Audio"),
    ocCurated("text-embedding-3-small", "embedding", "embeddings", OC_OPENAI_BASE),
    ocCurated("text-embedding-3-large", "embedding", "embeddings", OC_OPENAI_BASE),
    ocCurated("bge-m3", "embedding", "embeddings", OC_OPENAI_BASE),
)

val JEV_MODELS = listOf("jev-1.13-free", "jev-1.16", "jev-1.14", "jev-1.13")

private fun normalizeOcModel(item: JSONObject): OcModel {
    val api = item.optJSONObject("api") ?: JSONObject()
    val protocol = api.keys().asSequence().firstOrNull() ?: "chat-completions"
    val baseUrl = api.optJSONObject(protocol)?.optString("base_url")?.ifBlank { OC_OPENAI_BASE }
        ?: OC_OPENAI_BASE
    val inputs = item.optJSONObject("modalities")?.optJSONArray("input") ?: JSONArray()
    val inputLabels = mutableListOf<String>()
    var hasImage = false
    for (i in 0 until inputs.length()) {
        val raw = inputs.optString(i)
        val label = when {
            raw == "text" -> "Text"
            raw.startsWith("image") -> { hasImage = true; "Image" }
            raw.startsWith("audio") -> "Audio"
            raw.startsWith("video") -> "Video"
            raw.endsWith("pdf") -> "PDF"
            else -> raw
        }
        if (label !in inputLabels) inputLabels.add(label)
    }
    val textCost = item.optJSONObject("cost")?.optJSONObject("text")
    val inPrice = textCost?.optJSONObject("input")?.optDouble("price", -1.0)
    val outPrice = textCost?.optJSONObject("output")?.optDouble("price", -1.0)
    val price = when {
        inPrice == 0.0 -> "Free"
        inPrice != null && inPrice >= 0 -> if (outPrice != null && outPrice >= 0) "$$inPrice / $$outPrice" else "$$inPrice"
        else -> "—"
    }
    val ctx = item.optJSONObject("limit")?.optLong("context", 0) ?: 0
    return OcModel(
        id = item.optString("id"),
        name = item.optString("name").ifBlank { item.optString("id") },
        type = item.optString("type").ifBlank { "chat" },
        price = price,
        context = if (ctx > 0) "%,d".format(ctx) else "—",
        inputs = inputLabels.joinToString(", ").ifBlank { "Text" },
        protocol = protocol,
        baseUrl = baseUrl,
        hasImage = hasImage,
    )
}

private fun JSONArray.strings(): List<String> =
    (0 until length()).mapNotNull { optString(it).ifBlank { null } }

suspend fun fetchOcModels(apiKey: String): List<OcModel> = withContext(Dispatchers.IO) {
    val builder = Request.Builder().url("https://opencode.ai/inference/v1/models")
    if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer $apiKey")
    http.newCall(builder.build()).execute().use { resp ->
        if (!resp.isSuccessful) fail(resp, "OpenCode models")
        val data = JSONObject(resp.body!!.string()).optJSONArray("data") ?: JSONArray()
        val out = mutableListOf<OcModel>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            if (item.optString("id").isBlank()) continue
            out.add(normalizeOcModel(item))
        }
        out
    }
}

suspend fun fetchNvidiaModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
    val req = Request.Builder()
        .url("https://integrate.api.nvidia.com/v1/models")
        .header("Authorization", "Bearer $apiKey")
        .build()
    http.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) fail(resp, "NVIDIA models")
        val data = JSONObject(resp.body!!.string()).optJSONArray("data") ?: JSONArray()
        val ids = (0 until data.length()).mapNotNull { data.optJSONObject(it)?.optString("id")?.ifBlank { null } }
        val keywords = listOf("vision", "llava", "moondream", "omni", "qwen2-vl", "qwen2.5-vl", "phi-3", "phi-4", "internvl")
        ids.filter { id -> keywords.any { id.lowercase().contains(it) } }.ifEmpty { ids }
    }
}

suspend fun fetchCfModels(account: String, token: String, task: String): List<String> =
    withContext(Dispatchers.IO) {
        val url = "https://api.cloudflare.com/client/v4/accounts/$account/ai/models/search" +
            "?task=${Uri.encode(task)}&per_page=100"
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "Cloudflare models")
            val result = JSONObject(resp.body!!.string()).optJSONArray("result") ?: JSONArray()
            val names = mutableListOf<String>()
            for (i in 0 until result.length()) {
                val item = result.optJSONObject(i) ?: continue
                if (item.optBoolean("deprecated")) continue
                val name = item.optString("name").ifBlank { item.optString("id") }
                val taskName = item.optJSONObject("task")?.optString("name").orEmpty()
                if (taskName.isNotBlank() && !taskName.contains(task, ignoreCase = true) &&
                    !task.contains(taskName, ignoreCase = true)
                ) continue
                if (name.startsWith("@cf/")) names.add(name)
            }
            names
        }
    }

// ---------------------------------------------------------------------------
// Image helpers
// ---------------------------------------------------------------------------

fun decodeBitmapDownscaled(context: Context, uri: Uri, maxDim: Int = 1600): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    while (longest / (sample * 2) >= maxDim && sample < 16) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, opts)
    } ?: throw RuntimeException("Could not read the selected image.")
    if (maxOf(bmp.width, bmp.height) <= maxDim) return bmp
    val scale = maxDim.toFloat() / maxOf(bmp.width, bmp.height)
    val scaled = Bitmap.createScaledBitmap(
        bmp, (bmp.width * scale).toInt().coerceAtLeast(1),
        (bmp.height * scale).toInt().coerceAtLeast(1), true
    )
    if (scaled !== bmp) bmp.recycle()
    return scaled
}

fun bitmapToBytes(bitmap: Bitmap, format: Bitmap.CompressFormat, quality: Int = 88): ByteArray {
    val out = ByteArrayOutputStream()
    bitmap.compress(format, quality, out)
    return out.toByteArray()
}

fun bytesToDataUrl(bytes: ByteArray, mime: String): String =
    "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)

/** Renders each PDF page once and passes the bitmap to [block]. */
suspend fun forEachPdfPage(
    context: Context,
    uri: Uri,
    block: suspend (bitmap: Bitmap, page: Int, total: Int) -> Unit,
) {
    withContext(Dispatchers.IO) {
        val fd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw RuntimeException("Could not open the PDF file.")
        val renderer = try {
            PdfRenderer(fd)
        } catch (e: Exception) {
            fd.close()
            throw RuntimeException("Could not open the PDF file:\n${e.message}")
        }
        try {
            val total = renderer.pageCount
            if (total == 0) throw RuntimeException("This PDF has no pages.")
            for (index in 0 until total) {
                renderer.openPage(index).use { page ->
                    val zoom = 2.0f
                    val w = (page.width * zoom).toInt().coerceAtLeast(1)
                    val h = (page.height * zoom).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    try {
                        val matrix = Matrix().apply { postScale(zoom, zoom) }
                        page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        block(bitmap, index + 1, total)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        } finally {
            renderer.close()
            fd.close()
        }
    }
}

// ---------------------------------------------------------------------------
// Chat-style helpers shared by several providers
// ---------------------------------------------------------------------------

private fun extractChatText(data: JSONObject): String {
    val choices = data.optJSONArray("choices")
    val message = choices?.optJSONObject(0)?.optJSONObject("message")
    val content = message?.opt("content")
    if (content is String && content.isNotBlank()) return content
    if (content is JSONArray) {
        val parts = mutableListOf<String>()
        for (i in 0 until content.length()) {
            val part = content.optJSONObject(i)
            parts.add(part?.optString("text").orEmpty())
        }
        return parts.joinToString("\n").trim()
    }
    val reasoning = message?.optString("reasoning_content").orEmpty()
    if (reasoning.isNotBlank()) return reasoning
    val direct = choices?.optJSONObject(0)?.optString("text").orEmpty()
    if (direct.isNotBlank()) return direct
    for (key in listOf("response", "content", "text", "output")) {
        val v = data.optString(key)
        if (v.isNotBlank()) return v
    }
    return ""
}

private fun extractResponsesText(data: JSONObject): String {
    val direct = data.optString("output_text")
    if (direct.isNotBlank()) return direct
    val texts = mutableListOf<String>()
    val output = data.optJSONArray("output") ?: return ""
    for (i in 0 until output.length()) {
        val content = output.optJSONObject(i)?.optJSONArray("content") ?: continue
        for (j in 0 until content.length()) {
            val t = content.optJSONObject(j)?.optString("text").orEmpty()
            if (t.isNotBlank()) texts.add(t)
        }
    }
    return texts.joinToString("\n").trim()
}

// ---------------------------------------------------------------------------
// NVIDIA
// ---------------------------------------------------------------------------

val NVIDIA_CHAT_MODELS = listOf(
    "meta/llama-3.3-70b-instruct",
    "meta/llama-3.1-8b-instruct",
    "meta/llama-3.1-70b-instruct",
    "qwen/qwen2.5-32b-instruct",
    "qwen/qwen2.5-coder-32b-instruct",
    "nvidia/llama-3.1-nemotron-70b-instruct",
    "microsoft/phi-3.5-mini-instruct",
)

suspend fun fetchNvidiaChatModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
    val req = Request.Builder()
        .url("https://integrate.api.nvidia.com/v1/models")
        .header("Authorization", "Bearer $apiKey")
        .build()
    http.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) fail(resp, "NVIDIA models")
        val data = JSONObject(resp.body!!.string()).optJSONArray("data") ?: JSONArray()
        val ids = (0 until data.length())
            .mapNotNull { data.optJSONObject(it)?.optString("id")?.ifBlank { null } }
        val excluded = listOf(
            "embed", "rerank", "guard", "reward", "diffusion", "stable-video",
            "audio", "speech", "tts", "asr", "parakeet",
        )
        val chatIds = ids.filter { id -> excluded.none { id.lowercase().contains(it) } }
        (NVIDIA_CHAT_MODELS + chatIds).distinct()
    }
}

/** One chat turn on NVIDIA's OpenAI-compatible integrate API. Used by the
 *  Chat, Vision and Tools sections (and OCR, via [nvidiaOcr]). */
suspend fun nvidiaChat(
    apiKey: String, model: String, prompt: String, system: String = "",
    imageSource: String? = null,
): String = withContext(Dispatchers.IO) {
    val messages = JSONArray()
    if (system.isNotBlank()) {
        messages.put(JSONObject().put("role", "system").put("content", system))
    }
    val content: Any = if (!imageSource.isNullOrBlank()) {
        JSONArray()
            .put(JSONObject().put("type", "text").put("text", prompt))
            .put(JSONObject().put("type", "image_url")
                .put("image_url", JSONObject().put("url", imageSource)))
    } else {
        prompt
    }
    messages.put(JSONObject().put("role", "user").put("content", content))
    val payload = JSONObject()
        .put("model", model)
        .put("max_tokens", 8192)
        .put("stream", false)
        .put("temperature", 0.0)
        .put("messages", messages)
    val req = Request.Builder()
        .url("https://integrate.api.nvidia.com/v1/chat/completions")
        .header("Authorization", "Bearer $apiKey")
        .post(payload.body())
        .build()
    http.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) fail(resp, "NVIDIA chat")
        extractChatText(JSONObject(resp.body!!.string()))
    }
}

suspend fun nvidiaOcr(apiKey: String, model: String, imageSource: String): String {
    val text = nvidiaChat(apiKey, model, OCR_PROMPT, imageSource = imageSource)
    return text.ifBlank { "[The model returned no text. Try again.]" }
}

// ---------------------------------------------------------------------------
// Cloudflare
// ---------------------------------------------------------------------------

private fun cfRunUrl(account: String, model: String) =
    "https://api.cloudflare.com/client/v4/accounts/$account/ai/run/$model"

private fun cfPostJson(account: String, token: String, model: String, payload: JSONObject): JSONObject {
    val req = Request.Builder()
        .url(cfRunUrl(account, model))
        .header("Authorization", "Bearer $token")
        .post(payload.body())
        .build()
    http.newCall(req).execute().use { resp ->
        val text = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
            val detail = try {
                val errs = JSONObject(text).optJSONArray("errors")
                (0 until (errs?.length() ?: 0)).joinToString("; ") {
                    errs!!.optJSONObject(it)?.optString("message").orEmpty()
                }.ifBlank { text.take(1000) }
            } catch (_: Exception) { text.take(1000) }
            throw RuntimeException("Cloudflare API error (${resp.code}):\n$detail")
        }
        val body = JSONObject(text)
        if (body.optBoolean("success") == false) throw RuntimeException("Cloudflare API error:\n$text")
        return body.optJSONObject("result") ?: body
    }
}

suspend fun cfVision(account: String, token: String, model: String, jpegBytes: ByteArray, prompt: String): String =
    withContext(Dispatchers.IO) {
        val low = model.lowercase()
        if ("resnet" in low) {
            val imageArray = JSONArray()
            jpegBytes.forEach { imageArray.put(it.toInt() and 0xFF) }
            val result = cfPostJson(account, token, model, JSONObject().put("image", imageArray))
            val lines = mutableListOf<String>()
            if (result is JSONArray) {
                for (i in 0 until minOf(result.length(), 10)) {
                    val item = result.optJSONObject(i) ?: continue
                    lines.add("${item.optString("label", "?")} — ${item.optDouble("score", 0.0) * 100}%" )
                }
            }
            return@withContext lines.joinToString("\n").ifBlank { result.toString() }
        }
        val dataUrl = bytesToDataUrl(jpegBytes, "image/jpeg")
        val payload = JSONObject().put(
            "messages", JSONArray().put(
                JSONObject().put("role", "user").put(
                    "content", JSONArray()
                        .put(JSONObject().put("type", "text").put("text", prompt))
                        .put(JSONObject().put("type", "image_url")
                            .put("image_url", JSONObject().put("url", dataUrl)))
                )
            )
        )
        val result = cfPostJson(account, token, model, payload)
        extractChatText(result).ifBlank { "[The model returned no text]" }
    }

suspend fun cfGenerateImage(
    account: String, token: String, model: String, prompt: String,
    negative: String?, width: Int, height: Int, steps: Int, guidance: Double, seed: Int?,
): ByteArray = withContext(Dispatchers.IO) {
    val info = CF_IMAGE_INFO[model]
    val stepsParam = info?.stepsParam ?: "num_steps"
    val payload = JSONObject().put("prompt", prompt).put(stepsParam, steps)
    if (info?.supportsSize == true) payload.put("width", width).put("height", height)
    if (info?.supportsGuidance == true) payload.put("guidance", guidance)
    if (!negative.isNullOrBlank() && info?.supportsNegative == true) payload.put("negative_prompt", negative)
    if (seed != null && info?.supportsSeed == true) payload.put("seed", seed)
    val url = cfRunUrl(account, model)
    fun extractImage(bytes: ByteArray): ByteArray? {
        if (bytes.size > 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()) return bytes
        if (bytes.size > 2 && bytes[0].toInt() and 0xFF == 0xFF && bytes[1].toInt() and 0xFF == 0xD8) return bytes
        return try {
            val body = JSONObject(String(bytes))
            val b64 = body.optString("image").ifBlank {
                body.optJSONObject("result")?.optString("image").orEmpty()
            }
            if (b64.isNotBlank()) Base64.decode(b64.substringAfter(",", b64), Base64.DEFAULT) else null
        } catch (_: Exception) { null }
    }
    fun detailOf(bytes: ByteArray): String = try {
        JSONObject(String(bytes)).toString(2).take(1000)
    } catch (_: Exception) { String(bytes).take(1000) }

    val jsonReq = Request.Builder().url(url)
        .header("Authorization", "Bearer $token").post(payload.body()).build()
    http.newCall(jsonReq).execute().use { resp ->
        val bytes = resp.body?.bytes() ?: ByteArray(0)
        extractImage(bytes)?.let { return@withContext it }
        if (!resp.isSuccessful) throw RuntimeException(
            "Cloudflare image error (${resp.code} ${resp.message}) from POST $url:\n${detailOf(bytes)}")
        // Failed as JSON — retry as multipart form data (FLUX.2 partner models require it).
    }
    val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
    val keys = listOf("prompt", "negative_prompt", "width", "height", "guidance", "seed", stepsParam)
    for (key in keys) if (payload.has(key)) builder.addFormDataPart(key, payload.opt(key).toString())
    val mpReq = Request.Builder().url(url).header("Authorization", "Bearer $token")
        .post(builder.build()).build()
    http.newCall(mpReq).execute().use { resp ->
        val bytes = resp.body?.bytes() ?: ByteArray(0)
        extractImage(bytes)?.let { return@withContext it }
        throw RuntimeException(
            "Cloudflare image error (${resp.code} ${resp.message}) from POST $url:\n${detailOf(bytes)}")
    }
}

private data class CfImageInfo(
    val stepsParam: String, val supportsSize: Boolean, val supportsGuidance: Boolean,
    val supportsNegative: Boolean, val supportsSeed: Boolean,
)

private val CF_IMAGE_INFO = mapOf(
    "@cf/black-forest-labs/flux-2-klein-4b" to CfImageInfo("steps", true, false, false, true),
    "@cf/black-forest-labs/flux-2-klein-9b" to CfImageInfo("steps", true, false, false, true),
    "@cf/black-forest-labs/flux-2-dev" to CfImageInfo("steps", true, true, false, true),
    "@cf/black-forest-labs/flux-1-schnell" to CfImageInfo("steps", false, false, false, false),
)

suspend fun cfChat(account: String, token: String, model: String, prompt: String, system: String): String =
    withContext(Dispatchers.IO) {
        val messages = JSONArray()
        if (system.isNotBlank()) messages.put(JSONObject().put("role", "system").put("content", system))
        messages.put(JSONObject().put("role", "user").put("content", prompt))
        val result = cfPostJson(account, token, model, JSONObject().put("messages", messages))
        extractChatText(result)
    }

suspend fun cfTts(account: String, token: String, model: String, text: String): ByteArray =
    withContext(Dispatchers.IO) {
        val req = Request.Builder().url(cfRunUrl(account, model))
            .header("Authorization", "Bearer $token")
            .post(JSONObject().put("text", text).body()).build()
        http.newCall(req).execute().use { resp ->
            val bytes = resp.body?.bytes() ?: ByteArray(0)
            val isJson = (resp.header("Content-Type") ?: "").contains("application/json") ||
                (bytes.isNotEmpty() && bytes[0].toInt() == '{'.code)
            if (resp.isSuccessful && bytes.isNotEmpty() && !isJson) return@withContext bytes
            val detail = try {
                JSONObject(String(bytes)).toString(2).take(1000)
            } catch (_: Exception) { String(bytes).take(1000).ifBlank { "(empty response body)" } }
            throw RuntimeException(
                "Cloudflare TTS error (${resp.code} ${resp.message}) from POST ${cfRunUrl(account, model)}:\n$detail")
        }
    }

suspend fun cfStt(account: String, token: String, model: String, audio: ByteArray, mime: String): String =
    withContext(Dispatchers.IO) {
        val req = Request.Builder().url(cfRunUrl(account, model))
            .header("Authorization", "Bearer $token")
            .header("Content-Type", mime)
            .post(audio.toRequestBody(mime.toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "Cloudflare STT")
            val result = JSONObject(resp.body!!.string()).optJSONObject("result")
            result?.optString("text")?.trim()?.ifBlank { null }
                ?: findTranscripts(result?.toString().orEmpty())
        }
    }

private fun findTranscripts(jsonText: String): String = try {
    val obj = JSONObject(jsonText)
    obj.optString("transcript").trim()
} catch (_: Exception) { "" }

suspend fun cfTool(
    account: String, token: String, model: String, category: String,
    text: String, sourceLang: String, targetLang: String,
): String = withContext(Dispatchers.IO) {
    val payload = when (category) {
        "Embeddings" -> JSONObject().put("text", text)
        "Translation" -> JSONObject().put("text", text)
            .put("source_lang", sourceLang).put("target_lang", targetLang)
        "Reranking" -> {
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            JSONObject().put("query", lines.firstOrNull().orEmpty())
                .put("documents", JSONArray(lines.drop(1)))
        }
        "Moderation" -> JSONObject().put(
            "messages", JSONArray().put(JSONObject().put("role", "user").put("content", text)))
        "Turn Detection" -> JSONObject().put("text", text)
        else -> JSONObject().put(
            "messages", JSONArray().put(JSONObject().put("role", "user").put("content", text)))
    }
    val result = cfPostJson(account, token, model, payload)
    result.toString(2).take(20000)
}

// ---------------------------------------------------------------------------
// OpenCode inference API (chat / image / speech / transcription / embeddings / video / decisions)
// ---------------------------------------------------------------------------

fun resolveOcChatRoute(info: OcModel?): Pair<String, String> {
    val protocol = info?.protocol ?: "chat-completions"
    val base = info?.baseUrl?.ifBlank { OC_OPENAI_BASE } ?: OC_OPENAI_BASE
    return if (protocol == "responses") {
        "responses" to base.trimEnd('/')
    } else {
        // messages / generate-content models are also served (translated)
        // through Chat Completions, which keeps one code path for chat.
        "chat-completions" to OC_OPENAI_BASE
    }
}

suspend fun ocChat(
    apiKey: String, model: String, prompt: String, system: String = "",
    imageDataUrl: String? = null, protocol: String = "chat-completions",
    baseUrl: String = OC_OPENAI_BASE,
): String = withContext(Dispatchers.IO) {
    val headers = mapOf("Authorization" to "Bearer $apiKey", "Content-Type" to "application/json")
    val messages = JSONArray()
    if (system.isNotBlank()) messages.put(JSONObject().put("role", "system").put("content", system))
    val base = baseUrl.trimEnd('/')
    val payload: JSONObject
    val url: String
    if (protocol == "responses") {
        val parts = JSONArray().put(JSONObject().put("type", "input_text").put("text", prompt))
        if (!imageDataUrl.isNullOrBlank()) {
            parts.put(JSONObject().put("type", "input_image").put("image_url", imageDataUrl))
        }
        messages.put(JSONObject().put("role", "user").put("content", parts))
        payload = JSONObject().put("model", model).put("input", messages)
        url = "$base/responses"
    } else {
        val content: Any = if (!imageDataUrl.isNullOrBlank()) {
            JSONArray()
                .put(JSONObject().put("type", "text").put("text", prompt))
                .put(JSONObject().put("type", "image_url")
                    .put("image_url", JSONObject().put("url", imageDataUrl)))
        } else prompt
        messages.put(JSONObject().put("role", "user").put("content", content))
        payload = JSONObject().put("model", model).put("messages", messages)
        url = "$base/chat/completions"
    }
    val builder = Request.Builder().url(url).post(payload.body())
    headers.forEach { (k, v) -> builder.header(k, v) }
    http.newCall(builder.build()).execute().use { resp ->
        if (!resp.isSuccessful) fail(resp, "OpenCode chat")
        val data = JSONObject(resp.body!!.string())
        if (protocol == "responses") extractResponsesText(data) else extractChatText(data)
    }
}

suspend fun ocGenerateImage(apiKey: String, model: String, prompt: String, info: OcModel?): ByteArray =
    withContext(Dispatchers.IO) {
        val base = (info?.baseUrl ?: OC_OPENAI_BASE).trimEnd('/')
        val headers = mapOf("Authorization" to "Bearer $apiKey", "Content-Type" to "application/json")
        fun post(url: String, payload: JSONObject): okhttp3.Response {
            val b = Request.Builder().url(url).post(payload.body())
            headers.forEach { (k, v) -> b.header(k, v) }
            return http.newCall(b.build()).execute()
        }
        if ("google" in base) {
            val payload = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("IMAGE")))
            post("$base/models/$model:generateContent", payload).use { resp ->
                if (!resp.isSuccessful) fail(resp, "OpenCode image")
                val candidates = JSONObject(resp.body!!.string()).optJSONArray("candidates") ?: JSONArray()
                for (i in 0 until candidates.length()) {
                    val parts = candidates.optJSONObject(i)?.optJSONObject("content")
                        ?.optJSONArray("parts") ?: continue
                    for (j in 0 until parts.length()) {
                        val part = parts.optJSONObject(j) ?: continue
                        val inline = part.optJSONObject("inlineData") ?: continue
                        val data = inline.optString("data")
                        if (data.isNotBlank() && !part.optBoolean("thought")) {
                            return@withContext Base64.decode(data, Base64.DEFAULT)
                        }
                    }
                }
                throw RuntimeException("Google image response carried no image bytes.")
            }
        }
        val (url, payload) = if ("openrouter" in base) {
            base + "/images" to JSONObject().put("model", model).put("prompt", prompt)
                .put("output_format", "png")
        } else {
            base + "/images/generations" to JSONObject().put("model", model)
                .put("prompt", prompt).put("n", 1)
        }
        post(url, payload).use { resp ->
            if (!resp.isSuccessful) fail(resp, "OpenCode image")
            val rows = JSONObject(resp.body!!.string()).optJSONArray("data") ?: JSONArray()
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val b64 = row.optString("b64_json")
                if (b64.isNotBlank()) return@withContext Base64.decode(b64, Base64.DEFAULT)
                val imageUrl = row.optString("url")
                if (imageUrl.isNotBlank()) {
                    http.newCall(Request.Builder().url(imageUrl).build()).execute().use { got ->
                        if (got.isSuccessful) return@withContext got.body!!.bytes()
                    }
                }
            }
            throw RuntimeException("Image response carried no image bytes.")
        }
    }

suspend fun ocTts(apiKey: String, model: String, text: String, voice: String, info: OcModel?): ByteArray =
    withContext(Dispatchers.IO) {
        val base = (info?.baseUrl ?: OC_OPENAI_BASE).trimEnd('/')
        val payload = JSONObject().put("model", model).put("input", text).put("response_format", "mp3")
        if (voice.isNotBlank()) payload.put("voice", voice)
        val req = Request.Builder().url("$base/audio/speech")
            .header("Authorization", "Bearer $apiKey").post(payload.body()).build()
        http.newCall(req).execute().use { resp ->
            val bytes = resp.body?.bytes() ?: ByteArray(0)
            val isJson = (resp.header("Content-Type") ?: "").contains("application/json") ||
                (bytes.isNotEmpty() && bytes[0].toInt() == '{'.code)
            if (resp.isSuccessful && bytes.isNotEmpty() && !isJson) return@withContext bytes
            val detail = try {
                JSONObject(String(bytes)).toString(2).take(1000)
            } catch (_: Exception) { String(bytes).take(1000).ifBlank { "(empty response body)" } }
            throw RuntimeException(
                "OpenCode TTS error (${resp.code} ${resp.message}) from POST $base/audio/speech:\n$detail")
        }
    }

suspend fun ocTranscribe(
    apiKey: String, model: String, audio: ByteArray, filename: String, mime: String, info: OcModel?,
): String = withContext(Dispatchers.IO) {
    val base = (info?.baseUrl ?: OC_OPENAI_BASE).trimEnd('/')
    val body = MultipartBody.Builder().setType(MultipartBody.FORM)
        .addFormDataPart("model", model)
        .addFormDataPart("response_format", "json")
        .addFormDataPart("file", filename, audio.toRequestBody(mime.toMediaType()))
        .build()
    val req = Request.Builder().url("$base/audio/transcriptions")
        .header("Authorization", "Bearer $apiKey").post(body).build()
    http.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) fail(resp, "OpenCode transcription")
        val data = JSONObject(resp.body!!.string())
        data.optString("text").trim().ifBlank { data.toString(2).take(3000) }
    }
}

suspend fun ocEmbed(apiKey: String, model: String, text: String, info: OcModel?): String =
    withContext(Dispatchers.IO) {
        val base = (info?.baseUrl ?: OC_OPENAI_BASE).trimEnd('/')
        val payload = JSONObject().put("model", model).put("input", text)
        val req = Request.Builder().url("$base/embeddings")
            .header("Authorization", "Bearer $apiKey").post(payload.body()).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "OpenCode embeddings")
            val data = JSONObject(resp.body!!.string())
            val vector = data.optJSONArray("data")?.optJSONObject(0)?.optJSONArray("embedding")
            val preview = JSONArray()
            for (i in 0 until minOf(vector?.length() ?: 0, 10)) preview.put(vector!!.optDouble(i))
            JSONObject()
                .put("model", model)
                .put("dimensions", vector?.length() ?: 0)
                .put("embedding_preview", preview)
                .put("usage", data.optJSONObject("usage") ?: JSONObject.NULL)
                .toString(2)
        }
    }

suspend fun ocGenerateVideo(
    apiKey: String, model: String, prompt: String, info: OcModel?,
    progress: (String) -> Unit,
): ByteArray {
    val base = (info?.baseUrl ?: "").trimEnd('/')
    val headers = mapOf("Authorization" to "Bearer $apiKey", "Content-Type" to "application/json")
    val (createUrl, pollTemplate, createPayload, doneStatuses) = when {
        "google" in base -> Quad(
            "$base/interactions", "$base/interactions/{id}",
            JSONObject().put("model", model)
                .put("input", JSONArray().put(JSONObject().put("type", "text").put("text", prompt)))
                .put("response_format", JSONObject().put("type", "video")
                    .put("duration", "3s").put("resolution", "720p")),
            setOf("completed", "requires_action"),
        )
        "openrouter" in base -> Quad(
            "$base/videos", "$base/videos/{id}",
            JSONObject().put("model", model).put("prompt", prompt),
            setOf("completed"),
        )
        "xai" in base -> Quad(
            "$base/videos/generations", "$base/videos/{id}",
            JSONObject().put("model", model).put("prompt", prompt),
            setOf("done"),
        )
        else -> throw RuntimeException("Video generation for '$model' is not supported in this app yet.")
    }
    val createBuilder = Request.Builder().url(createUrl).post(createPayload.body())
    headers.forEach { (k, v) -> createBuilder.header(k, v) }
    val created = withContext(Dispatchers.IO) {
        http.newCall(createBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "OpenCode video")
            JSONObject(resp.body!!.string())
        }
    }
    val jobId = created.optString("request_id").ifBlank { created.optString("id") }
    if (jobId.isBlank()) throw RuntimeException("Video create returned no job id:\n$created")
    progress("Video job $jobId started — waiting…")
    repeat(120) {
        delay(5000)
        val pollBuilder = Request.Builder().url(pollTemplate.replace("{id}", jobId))
        headers.forEach { (k, v) -> pollBuilder.header(k, v) }
        val job = withContext(Dispatchers.IO) {
            http.newCall(pollBuilder.build()).execute().use { resp ->
                if (resp.code == 404) null else {
                    if (!resp.isSuccessful) fail(resp, "OpenCode video")
                    JSONObject(resp.body!!.string())
                }
            }
        } ?: return@repeat
        val status = job.optString("status").lowercase()
        val extra = if (job.has("progress")) " (${job.opt("progress")}%)" else ""
        progress("Video job $jobId: $status$extra")
        if (status in doneStatuses) {
            if ("google" in base) {
                val steps = job.optJSONArray("steps") ?: JSONArray()
                for (i in 0 until steps.length()) {
                    val step = steps.optJSONObject(i) ?: continue
                    if (step.optString("type") != "model_output") continue
                    val content = step.optJSONArray("content") ?: continue
                    for (j in 0 until content.length()) {
                        val part = content.optJSONObject(j) ?: continue
                        if (part.optString("type") == "video" && part.optString("data").isNotBlank()) {
                            return Base64.decode(part.optString("data"), Base64.DEFAULT)
                        }
                    }
                }
                throw RuntimeException("Completed video job carried no video bytes.")
            }
            var url = job.optJSONObject("video")?.optString("url").orEmpty()
            if (url.isBlank()) url = job.optJSONArray("unsigned_urls")?.optString(0).orEmpty()
            if (url.isBlank()) throw RuntimeException("Completed video job carried no download URL.")
            return withContext(Dispatchers.IO) {
                val dl = Request.Builder().url(url)
                if ("openrouter" in base) dl.header("Authorization", "Bearer $apiKey")
                http.newCall(dl.build()).execute().use { got ->
                    if (!got.isSuccessful) throw RuntimeException("Downloading the finished video failed (${got.code}).")
                    got.body!!.bytes()
                }
            }
        }
        if (status in setOf("failed", "cancelled", "expired", "incomplete")) {
            val detail = job.opt("error") ?: job.opt("errors") ?: "no detail given"
            throw RuntimeException("Video job failed ($status): $detail")
        }
    }
    throw RuntimeException("Video job timed out after 10 minutes of polling.")
}

private data class Quad(val a: String, val b: String, val c: JSONObject, val d: Set<String>)

// ---------------------------------------------------------------------------
// User-added custom providers (OpenAI-compatible or Anthropic-compatible)
// ---------------------------------------------------------------------------

/** Cleans a user-typed Base URL: trims spaces/slashes, removes a pasted
 *  endpoint suffix (/chat/completions, /messages, /models, …), adds https://
 *  when the scheme is missing, and appends /v1 to a bare host (both the
 *  OpenAI and Anthropic protocols serve their endpoints under /v1). */
fun normalizeCustomBase(raw: String): String {
    var base = raw.trim().trimEnd('/')
    if (base.isEmpty()) return base
    if (!base.contains("://")) base = "https://$base"
    val suffixes = listOf(
        "/chat/completions", "/completions", "/messages", "/responses", "/models",
        "/images/generations", "/audio/speech", "/audio/transcriptions", "/embeddings",
    )
    for (suffix in suffixes) {
        if (base.endsWith(suffix, ignoreCase = true)) {
            base = base.dropLast(suffix.length).trimEnd('/')
            break
        }
    }
    val afterScheme = base.substring(base.indexOf("://") + 3)
    if (!afterScheme.contains('/')) base = "$base/v1"
    return base
}

private fun customBase(provider: CustomProvider): String =
    normalizeCustomBase(provider.baseUrl)

suspend fun fetchCustomModels(baseUrl: String, apiKey: String, protocol: String): List<String> =
    withContext(Dispatchers.IO) {
        val base = normalizeCustomBase(baseUrl)
        val builder = Request.Builder().url("$base/models")
        if (protocol == "anthropic") {
            builder.header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
        } else {
            builder.header("Authorization", "Bearer $apiKey")
        }
        http.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "Custom provider models")
            val data = JSONObject(resp.body!!.string()).optJSONArray("data") ?: JSONArray()
            (0 until data.length()).mapNotNull {
                data.optJSONObject(it)?.optString("id")?.ifBlank { null }
            }
        }
    }

private fun anthropicHeaders(apiKey: String): Map<String, String> = mapOf(
    "x-api-key" to apiKey,
    "anthropic-version" to "2023-06-01",
    "Content-Type" to "application/json",
)

suspend fun downloadBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
    http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
        if (!resp.isSuccessful) fail(resp, "Download")
        resp.body!!.bytes()
    }
}

suspend fun customChat(
    provider: CustomProvider, model: String, prompt: String, system: String = "",
    imageBytes: ByteArray? = null, imageMime: String = "image/jpeg",
): String = withContext(Dispatchers.IO) {
    val base = customBase(provider)
    if (provider.protocol == "anthropic") {
        val content: Any = if (imageBytes != null) {
            JSONArray()
                .put(JSONObject().put("type", "text").put("text", prompt))
                .put(JSONObject().put("type", "image").put(
                    "source", JSONObject()
                        .put("type", "base64")
                        .put("media_type", imageMime)
                        .put("data", Base64.encodeToString(imageBytes, Base64.NO_WRAP))))
        } else prompt
        val payload = JSONObject()
            .put("model", model)
            .put("max_tokens", 4096)
            .put("messages", JSONArray().put(
                JSONObject().put("role", "user").put("content", content)))
        if (system.isNotBlank()) payload.put("system", system)
        val builder = Request.Builder().url("$base/messages").post(payload.body())
        anthropicHeaders(provider.apiKey).forEach { (k, v) -> builder.header(k, v) }
        http.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "Custom provider (Anthropic)")
            val contentArr = JSONObject(resp.body!!.string()).optJSONArray("content") ?: JSONArray()
            val texts = mutableListOf<String>()
            for (i in 0 until contentArr.length()) {
                val part = contentArr.optJSONObject(i) ?: continue
                if (part.optString("type") == "text") texts.add(part.optString("text"))
            }
            texts.joinToString("\n").trim()
        }
    } else {
        val messages = JSONArray()
        if (system.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", system))
        }
        val content: Any = if (imageBytes != null) {
            JSONArray()
                .put(JSONObject().put("type", "text").put("text", prompt))
                .put(JSONObject().put("type", "image_url").put(
                    "image_url", JSONObject().put("url", bytesToDataUrl(imageBytes, imageMime))))
        } else prompt
        messages.put(JSONObject().put("role", "user").put("content", content))
        val payload = JSONObject().put("model", model).put("messages", messages)
        val req = Request.Builder().url("$base/chat/completions")
            .header("Authorization", "Bearer ${provider.apiKey}")
            .post(payload.body()).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "Custom provider (OpenAI)")
            extractChatText(JSONObject(resp.body!!.string()))
        }
    }
}

suspend fun customGenerateImage(provider: CustomProvider, model: String, prompt: String): ByteArray =
    withContext(Dispatchers.IO) {
        if (provider.protocol == "anthropic") throw RuntimeException(
            "Anthropic-compatible providers have no image generation endpoint. Use an OpenAI-compatible provider here.")
        val payload = JSONObject().put("model", model).put("prompt", prompt).put("n", 1)
        val req = Request.Builder().url("${customBase(provider)}/images/generations")
            .header("Authorization", "Bearer ${provider.apiKey}").post(payload.body()).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "Custom provider image")
            val rows = JSONObject(resp.body!!.string()).optJSONArray("data") ?: JSONArray()
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val b64 = row.optString("b64_json")
                if (b64.isNotBlank()) return@withContext Base64.decode(b64, Base64.DEFAULT)
                val url = row.optString("url")
                if (url.isNotBlank()) {
                    http.newCall(Request.Builder().url(url).build()).execute().use { got ->
                        if (got.isSuccessful) return@withContext got.body!!.bytes()
                    }
                }
            }
            throw RuntimeException("Image response carried no image bytes.")
        }
    }

suspend fun customTts(provider: CustomProvider, model: String, text: String, voice: String = ""): ByteArray =
    withContext(Dispatchers.IO) {
        if (provider.protocol == "anthropic") throw RuntimeException(
            "Anthropic-compatible providers have no speech endpoint. Use an OpenAI-compatible provider here.")
        val payload = JSONObject().put("model", model).put("input", text).put("response_format", "mp3")
        if (voice.isNotBlank()) payload.put("voice", voice)
        val req = Request.Builder().url("${customBase(provider)}/audio/speech")
            .header("Authorization", "Bearer ${provider.apiKey}").post(payload.body()).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "Custom provider TTS")
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

suspend fun customTranscribe(
    provider: CustomProvider, model: String, audio: ByteArray,
    filename: String, mime: String,
): String = withContext(Dispatchers.IO) {
    if (provider.protocol == "anthropic") throw RuntimeException(
        "Anthropic-compatible providers have no transcription endpoint. Use an OpenAI-compatible provider here.")
    val body = MultipartBody.Builder().setType(MultipartBody.FORM)
        .addFormDataPart("model", model)
        .addFormDataPart("file", filename, audio.toRequestBody(mime.toMediaType()))
        .build()
    val req = Request.Builder().url("${customBase(provider)}/audio/transcriptions")
        .header("Authorization", "Bearer ${provider.apiKey}").post(body).build()
    http.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) fail(resp, "Custom provider transcription")
        val data = JSONObject(resp.body!!.string())
        data.optString("text").trim().ifBlank { data.toString(2).take(3000) }
    }
}

suspend fun customEmbed(provider: CustomProvider, model: String, text: String): String =
    withContext(Dispatchers.IO) {
        if (provider.protocol == "anthropic") throw RuntimeException(
            "Anthropic-compatible providers have no embeddings endpoint. Use an OpenAI-compatible provider here.")
        val payload = JSONObject().put("model", model).put("input", text)
        val req = Request.Builder().url("${customBase(provider)}/embeddings")
            .header("Authorization", "Bearer ${provider.apiKey}").post(payload.body()).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "Custom provider embeddings")
            val data = JSONObject(resp.body!!.string())
            val vector = data.optJSONArray("data")?.optJSONObject(0)?.optJSONArray("embedding")
            val preview = JSONArray()
            for (i in 0 until minOf(vector?.length() ?: 0, 10)) preview.put(vector!!.optDouble(i))
            JSONObject()
                .put("model", model)
                .put("dimensions", vector?.length() ?: 0)
                .put("embedding_preview", preview)
                .put("usage", data.optJSONObject("usage") ?: JSONObject.NULL)
                .toString(2)
        }
    }

suspend fun customGenerateVideo(
    provider: CustomProvider, model: String, prompt: String,
    progress: (String) -> Unit,
): ByteArray {
    if (provider.protocol == "anthropic") throw RuntimeException(
        "Anthropic-compatible providers have no video endpoint. Use an OpenAI-compatible provider here.")
    val base = customBase(provider)
    val createReq = Request.Builder().url("$base/videos")
        .header("Authorization", "Bearer ${provider.apiKey}")
        .post(JSONObject().put("model", model).put("prompt", prompt).body()).build()
    val created = withContext(Dispatchers.IO) {
        http.newCall(createReq).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "Custom provider video")
            JSONObject(resp.body!!.string())
        }
    }
    val jobId = created.optString("id").ifBlank { created.optString("request_id") }
    if (jobId.isBlank()) throw RuntimeException("Video create returned no job id:\n${created.toString().take(800)}")
    progress("Video job $jobId started — waiting…")
    repeat(120) {
        delay(5000)
        val pollReq = Request.Builder().url("$base/videos/$jobId")
            .header("Authorization", "Bearer ${provider.apiKey}").build()
        val job = withContext(Dispatchers.IO) {
            http.newCall(pollReq).execute().use { resp ->
                if (resp.code == 404) null else {
                    if (!resp.isSuccessful) fail(resp, "Custom provider video")
                    JSONObject(resp.body!!.string())
                }
            }
        } ?: return@repeat
        val status = job.optString("status").lowercase()
        progress("Video job $jobId: $status")
        if (status == "completed" || status == "done") {
            val fileBytes = withContext(Dispatchers.IO) {
                val contentReq = Request.Builder().url("$base/videos/$jobId/content")
                    .header("Authorization", "Bearer ${provider.apiKey}").build()
                http.newCall(contentReq).execute().use { got ->
                    if (!got.isSuccessful) throw RuntimeException(
                        "Downloading the finished video failed (${got.code}).")
                    got.body!!.bytes()
                }
            }
            return fileBytes
        }
        if (status in setOf("failed", "cancelled", "expired")) {
            throw RuntimeException("Video job failed ($status): ${job.opt("error") ?: "no detail given"}")
        }
    }
    throw RuntimeException("Video job timed out after 10 minutes of polling.")
}

// ---------------------------------------------------------------------------
// Jev decisions (System One, via the OpenCode inference API)
// ---------------------------------------------------------------------------

suspend fun askJev(apiKey: String, model: String, state: String, questions: JSONObject): JSONObject =
    withContext(Dispatchers.IO) {
        val payload = JSONObject().put("model", model).put("state", state).put("questions", questions)
        val req = Request.Builder()
            .url("https://opencode.ai/inference/systemone/v1/systemone")
            .header("Authorization", "Bearer $apiKey")
            .post(payload.body())
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) fail(resp, "OpenCode Jev")
            JSONObject(resp.body!!.string())
        }
    }

fun buildJevQuestion(type: String, instructions: String, criteriaText: String): JSONObject {
    val q = JSONObject().put("type", type).put("instructions", instructions)
    when (type) {
        "choice" -> {
            val criteria = JSONObject()
            criteriaText.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
                if ("=" in line) {
                    val (name, desc) = line.split("=", limit = 2)
                    criteria.put(name.trim(), desc.trim().ifBlank { JSONObject.NULL })
                } else {
                    criteria.put(line, JSONObject.NULL)
                }
            }
            if (criteria.length() < 2) throw IllegalArgumentException(
                "A Choice question needs at least two options, one per line (name = description).")
            q.put("criteria", criteria)
        }
        "score" -> {
            val levels = criteriaText.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (levels.size < 2) throw IllegalArgumentException(
                "A Score question needs at least two levels, one per line from lowest to highest.")
            q.put("criteria", JSONArray(levels))
        }
    }
    return q
}

fun formatJevAnswer(type: String, answer: JSONObject): String {
    val lines = mutableListOf<String>()
    when (type) {
        "noul" -> {
            val p = answer.optDouble("noul", 0.0)
            val verdict = when {
                p >= 0.7 -> "Yes"
                p <= 0.3 -> "No"
                else -> "Uncertain — review"
            }
            lines += "Answer: $verdict"
            lines += "Probability of \"yes\": ${"%.2f".format(p)} (${"%.1f".format(p * 100)}%)"
        }
        "choice" -> {
            lines += "Choice: ${answer.optString("choice")}"
            if (answer.has("confidence")) lines += "Confidence: ${"%.2f".format(answer.optDouble("confidence"))}"
            val probs = answer.optJSONObject("probabilities")
            if (probs != null) {
                val sorted = probs.keys().asSequence().sortedByDescending { probs.optDouble(it) }
                lines += ""; lines += "Probabilities:"
                sorted.forEach { lines += "  $it: ${"%.3f".format(probs.optDouble(it))}" }
            }
        }
        "score" -> {
            lines += "Score: ${"%.2f".format(answer.optDouble("score"))}"
            if (answer.has("confidence")) lines += "Confidence: ${"%.2f".format(answer.optDouble("confidence"))}"
            val probs = answer.optJSONObject("probabilities")
            val legend = answer.optJSONObject("legend")
            if (probs != null) {
                lines += ""; lines += "Levels:"
                probs.keys().asSequence()
                    .sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
                    .forEach { level ->
                        val desc = legend?.optString(level).orEmpty()
                        lines += "  level $level: ${"%.3f".format(probs.optDouble(level))}" +
                            if (desc.isNotBlank()) " — $desc" else ""
                    }
            }
        }
        else -> return answer.toString(2)
    }
    return lines.joinToString("\n")
}
