package com.imagetools.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/** End-to-end network self-test shown in Settings -> Diagnostics. It isolates
 *  the failing layer (connectivity state -> DNS -> TCP -> HTTPS/TLS) and then
 *  checks every saved key and custom provider with a real request, writing
 *  each line to the activity log so the actual cause is visible without
 *  guessing. Runs entirely on the IO dispatcher. */
suspend fun runDiagnostics(context: Context, prefs: Prefs): String = withContext(Dispatchers.IO) {
    val report = StringBuilder()
    var problems = 0

    fun line(text: String, problem: Boolean = false) {
        if (problem) problems++
        val marked = if (problem) "FAIL  $text" else "OK    $text"
        report.append(marked).append('\n')
        LogStore.log("DIAG $marked", if (problem) "WARN" else "INFO")
    }

    fun raw(text: String) {
        report.append("      ").append(text).append('\n')
        LogStore.log("DIAG       $text", "INFO")
    }

    line(
        "App $APP_VERSION · Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}) · " +
            "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
    )

    // 1) Connectivity state
    try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork
        if (network == null) {
            line("Active network: none (device reports no network)", problem = true)
        } else {
            val caps = cm.getNetworkCapabilities(network)
            val transports = buildList {
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) add("VPN")
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) add("WiFi")
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) add("Cellular")
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true) add("Ethernet")
            }.ifEmpty { listOf("unknown") }
            val internet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            val proxy = System.getProperty("http.proxyHost")
                ?.let { "$it:${System.getProperty("http.proxyPort")}" } ?: "system default"
            line(
                "Active network: ${transports.joinToString("+")} · internet=$internet · validated=$validated · proxy=$proxy",
                problem = !internet,
            )
        }
    } catch (e: Exception) {
        line("Network state check failed: ${describeError(e)}", problem = true)
    }

    // 2) Unauthenticated connectivity probes to isolate the failing layer
    val hosts = listOf(
        "OpenCode" to "opencode.ai",
        "NVIDIA" to "integrate.api.nvidia.com",
        "Cloudflare" to "api.cloudflare.com",
    )
    for ((name, host) in hosts) {
        try {
            val t0 = System.nanoTime()
            val addrs = InetAddress.getAllByName(host)
            line("$name DNS $host -> ${addrs.joinToString { it.hostAddress ?: "?" }} (${(System.nanoTime() - t0) / 1_000_000} ms)")
        } catch (e: Exception) {
            line("$name DNS $host failed: ${describeError(e)}", problem = true)
            continue
        }
        try {
            val t0 = System.nanoTime()
            Socket().use { socket -> socket.connect(InetSocketAddress(host, 443), 15000) }
            line("$name TCP $host:443 connected (${(System.nanoTime() - t0) / 1_000_000} ms)")
        } catch (e: Exception) {
            line("$name TCP $host:443 failed: ${describeError(e)}", problem = true)
            continue
        }
        try {
            val t0 = System.nanoTime()
            http.newCall(Request.Builder().url("https://$host/").build()).execute().use { resp ->
                line("$name HTTPS GET https://$host/ -> ${resp.code} ${resp.message} (${(System.nanoTime() - t0) / 1_000_000} ms)")
            }
        } catch (e: Exception) {
            line("$name HTTPS/TLS to $host failed: ${describeError(e)}", problem = true)
        }
    }

    // 3) Real authenticated requests with the credentials saved on this device
    if (prefs.ocKey.isBlank()) {
        raw("OpenCode key: not saved in Settings")
    } else {
        try {
            val models = fetchOcModels(prefs.ocKey)
            line("OpenCode key accepted (${models.size} models)")
        } catch (e: Exception) {
            line("OpenCode key/request failed: ${describeError(e)}", problem = true)
        }
    }
    if (prefs.nvidiaKey.isBlank()) {
        raw("NVIDIA key: not saved in Settings")
    } else {
        try {
            val models = fetchNvidiaModels(prefs.nvidiaKey)
            line("NVIDIA key accepted (${models.size} models)")
        } catch (e: Exception) {
            line("NVIDIA key/request failed: ${describeError(e)}", problem = true)
        }
    }
    if (prefs.cfAccount.isBlank() || prefs.cfToken.isBlank()) {
        raw("Cloudflare credentials: not fully saved in Settings")
    } else {
        try {
            val models = fetchCfModels(prefs.cfAccount, prefs.cfToken, "Text Generation")
            line("Cloudflare account/token accepted (${models.size} text-generation models)")
        } catch (e: Exception) {
            line("Cloudflare credentials/request failed: ${describeError(e)}", problem = true)
        }
    }
    val customs = prefs.customProviders()
    if (customs.isEmpty()) {
        raw("Custom providers: none saved")
    } else {
        for (cp in customs) {
            val url = normalizeCustomBase(cp.baseUrl)
            try {
                val ids = fetchCustomModels(cp.baseUrl, cp.apiKey, cp.protocol)
                line("Custom '${cp.name}' ($url) accepted (${ids.size} models)")
            } catch (e: Exception) {
                line("Custom '${cp.name}' ($url) failed: ${describeError(e)}", problem = true)
            }
        }
    }

    val summary = if (problems == 0) "Diagnostics finished: no problems found."
    else "Diagnostics finished: $problems problem(s) found."
    report.append(summary).append('\n')
    LogStore.log("DIAG $summary", if (problems == 0) "INFO" else "ERROR")
    report.toString()
}
