package com.imagetools.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val APP_VERSION: String = BuildConfig.VERSION_NAME

/** A user-added provider from the Settings tab. [protocol] is "openai"
 *  (OpenAI-compatible REST) or "anthropic" (Anthropic Messages API). */
data class CustomProvider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val protocol: String,
    val models: List<String> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("baseUrl", baseUrl)
        .put("apiKey", apiKey).put("protocol", protocol)
        .put("models", JSONArray(models))

    companion object {
        fun fromJson(obj: JSONObject): CustomProvider {
            val arr = obj.optJSONArray("models") ?: JSONArray()
            val models = (0 until arr.length()).mapNotNull { arr.optString(it).ifBlank { null } }
            return CustomProvider(
                id = obj.optString("id"),
                name = obj.optString("name"),
                baseUrl = obj.optString("baseUrl"),
                apiKey = obj.optString("apiKey"),
                protocol = obj.optString("protocol", "openai"),
                models = models,
            )
        }
    }
}

/** Per-provider settings. Credentials live in their own keys, model and
 *  provider choices per section are stored separately, so switching a
 *  provider never overwrites another provider's values. */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.getSharedPreferences("image_tools_settings", Context.MODE_PRIVATE)

    fun get(key: String, default: String = ""): String = sp.getString(key, default) ?: default
    fun put(key: String, value: String) { sp.edit().putString(key, value).apply() }
    fun getBool(key: String, default: Boolean = false): Boolean = sp.getBoolean(key, default)
    fun putBool(key: String, value: Boolean) { sp.edit().putBoolean(key, value).apply() }

    // Credentials
    var nvidiaKey: String
        get() = get("nvidia_key"); set(v) = put("nvidia_key", v)
    var cfAccount: String
        get() = get("cf_account"); set(v) = put("cf_account", v)
    var cfToken: String
        get() = get("cf_token"); set(v) = put("cf_token", v)
    var ocKey: String
        get() = get("oc_key"); set(v) = put("oc_key", v)

    /** User-added custom providers, stored as one JSON array. */
    fun customProviders(): List<CustomProvider> {
        val raw = get("custom_providers", "[]")
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { CustomProvider.fromJson(it) }
            }.filter { it.id.isNotBlank() && it.baseUrl.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveCustomProviders(providers: List<CustomProvider>) {
        val arr = JSONArray()
        providers.forEach { arr.put(it.toJson()) }
        put("custom_providers", arr.toString())
    }

    fun customProvider(id: String): CustomProvider? =
        customProviders().firstOrNull { it.id == id }

    fun upsertCustomProvider(provider: CustomProvider) {
        val list = customProviders().toMutableList()
        val index = list.indexOfFirst { it.id == provider.id }
        if (index >= 0) list[index] = provider else list.add(provider)
        saveCustomProviders(list)
    }

    fun deleteCustomProvider(id: String) {
        saveCustomProviders(customProviders().filterNot { it.id == id })
    }
}

/** Provider key used inside sections for a custom provider. */
fun customProviderKey(id: String) = "custom:$id"
fun customIdFromKey(key: String): String? =
    if (key.startsWith("custom:")) key.removePrefix("custom:") else null

/** Human-readable, complete description of an error (never truncated to the
 *  first line, so the real reason reaches both the status text and the log). */
fun describeError(e: Throwable): String {
    val sb = StringBuilder()
    sb.append(e.javaClass.simpleName)
    val msg = e.message?.trim().orEmpty()
    if (msg.isNotEmpty()) sb.append(": ").append(msg.take(1800))
    var cause = e.cause
    var depth = 0
    while (cause != null && cause !== e && depth < 2) {
        sb.append("\ncaused by ").append(cause.javaClass.simpleName)
        val cmsg = cause.message?.trim().orEmpty()
        if (cmsg.isNotEmpty()) sb.append(": ").append(cmsg.take(600))
        cause = cause.cause
        depth++
    }
    return sb.toString()
}

/** In-memory + on-disk activity log, shown in the Settings tab.
 *  Safe to call from any thread: the in-memory list is only touched on the
 *  main thread and file writes happen on one background thread in order. */
object LogStore {
    val lines = mutableStateListOf<String>()
    /** Last error, shown as a persistent banner above the section tabs so
     *  failures are visible no matter which screen is open or scrolled. */
    var lastError by mutableStateOf<String?>(null)
        private set
    private var file: File? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "log-writer").apply { isDaemon = true }
    }

    private fun stamp(): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    fun init(context: Context) {
        if (file == null) {
            file = File(context.filesDir, "app.log")
            // Show the tail of any previous session too.
            try {
                if (file!!.exists()) {
                    val previous = file!!.readLines().takeLast(300)
                    lines.addAll(previous)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun addLine(line: String) {
        lines.add(line)
        while (lines.size > 1000) lines.removeAt(0)
    }

    fun log(message: String, level: String = "INFO") {
        val line = "[${stamp()}] [$level] $message"
        val f = file
        if (f != null) {
            try {
                writer.execute {
                    try { f.appendText(line + "\n") } catch (_: Exception) {}
                }
            } catch (_: Exception) {}
        }
        val onMain = android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
        if (onMain) {
            addLine(line)
        } else {
            mainHandler.post { addLine(line) }
        }
        if (level == "ERROR") {
            val shown = message.take(600)
            if (onMain) lastError = shown else mainHandler.post { lastError = shown }
        }
    }

    fun logError(prefix: String, e: Throwable) {
        log("$prefix: ${describeError(e)}", "ERROR")
    }

    /** Synchronous append used from the crash handler, where queued writes
     *  would be lost when the process exits. */
    fun logNow(message: String, level: String = "INFO") {
        val line = "[${stamp()}] [$level] $message"
        try { file?.appendText(line + "\n") } catch (_: Exception) {}
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) addLine(line)
    }

    fun clearError() { lastError = null }

    fun clear() {
        lines.clear()
        lastError = null
        val f = file
        if (f != null) {
            try {
                writer.execute {
                    try { f.writeText("") } catch (_: Exception) {}
                }
            } catch (_: Exception) {}
        }
    }

    fun allText(): String = lines.joinToString("\n")
}
