package com.imagetools.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
}

/** In-memory + on-disk activity log, shown in the Settings tab. */
object LogStore {
    val lines = mutableStateListOf<String>()
    private var file: File? = null
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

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

    fun log(message: String, level: String = "INFO") {
        val line = "[${timeFormat.format(Date())}] [$level] $message"
        lines.add(line)
        while (lines.size > 1000) lines.removeAt(0)
        try {
            file?.appendText(line + "\n")
        } catch (_: Exception) {
        }
    }

    fun clear() {
        lines.clear()
        try { file?.writeText("") } catch (_: Exception) {}
    }

    fun allText(): String = lines.joinToString("\n")
}
