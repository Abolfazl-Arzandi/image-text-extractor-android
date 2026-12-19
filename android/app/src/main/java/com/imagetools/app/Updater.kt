package com.imagetools.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale

/** GitHub repository that hosts releases and the APK asset. */
const val UPDATE_REPO = "Abolfazl-Arzandi/image-text-extractor-android"
const val UPDATE_ASSET_NAME = "ImageTools-Android.apk"

private const val LATEST_RELEASE_URL =
    "https://api.github.com/repos/$UPDATE_REPO/releases/latest"

/** Latest published (non-draft, non-prerelease) GitHub release. */
data class GitHubRelease(
    val tag: String,
    val name: String,
    val htmlUrl: String,
    val notes: String,
    val apkUrl: String?,
    val apkSize: Long,
    val publishedAt: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val current: String, val latestTag: String) : UpdateState
    data class Downloading(val release: GitHubRelease, val bytes: Long, val total: Long) : UpdateState
    data class Ready(val release: GitHubRelease, val apk: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/** Compares dotted version strings ("v1.2" vs "1.2.0"); returns > 0 when [a]
 *  is newer than [b], 0 when equal and < 0 when older. */
fun compareVersions(a: String, b: String): Int {
    fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V")
            .substringBefore("-").substringBefore("+")
            .split(".").map { it.trim().toIntOrNull() ?: 0 }
    val pa = parts(a)
    val pb = parts(b)
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val x = pa.getOrElse(i) { 0 }
        val y = pb.getOrElse(i) { 0 }
        if (x != y) return x.compareTo(y)
    }
    return 0
}

/** Fetches the latest release metadata from the GitHub REST API. */
suspend fun fetchLatestRelease(): GitHubRelease = withContext(Dispatchers.IO) {
    val req = Request.Builder()
        .url(LATEST_RELEASE_URL)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "ImageTools-Android/$APP_VERSION")
        .build()
    http.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
            val raw = try {
                resp.body?.string()?.replace(Regex("\\s+"), " ")?.take(600).orEmpty()
            } catch (_: Exception) { "" }
            throw IOException(
                "GitHub API returned HTTP ${resp.code} ${resp.message}" +
                    if (raw.isNotBlank()) ": $raw" else ""
            )
        }
        val text = resp.body?.string().orEmpty()
        if (text.isBlank()) throw IOException("GitHub API returned an empty response")
        val json = JSONObject(text)
        val tag = json.optString("tag_name").trim()
        if (tag.isBlank()) throw IOException("GitHub release has no tag_name")

        var apkUrl: String? = null
        var apkSize = 0L
        var fallbackUrl: String? = null
        var fallbackSize = 0L
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                val url = asset.optString("browser_download_url").trim()
                if (url.isBlank()) continue
                if (name == UPDATE_ASSET_NAME) {
                    apkUrl = url
                    apkSize = asset.optLong("size")
                    break
                }
                if (fallbackUrl == null && name.endsWith(".apk", ignoreCase = true)) {
                    fallbackUrl = url
                    fallbackSize = asset.optLong("size")
                }
            }
        }
        if (apkUrl == null) {
            apkUrl = fallbackUrl
            apkSize = fallbackSize
        }

        GitHubRelease(
            tag = tag,
            name = json.optString("name").ifBlank { tag },
            htmlUrl = json.optString("html_url"),
            notes = json.optString("body"),
            apkUrl = apkUrl,
            apkSize = apkSize,
            publishedAt = json.optString("published_at"),
        )
    }
}

/** Downloads the release APK into app-private cache and returns the file.
 *  [onProgress] runs on the main thread with (bytesDownloaded, totalBytes). */
suspend fun downloadReleaseApk(
    context: Context,
    release: GitHubRelease,
    onProgress: (Long, Long) -> Unit,
): File = withContext(Dispatchers.IO) {
    val url = release.apkUrl?.takeIf { it.isNotBlank() }
        ?: throw IOException("Release ${release.tag} has no $UPDATE_ASSET_NAME asset attached")
    val safeTag = release.tag.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val dir = File(context.cacheDir, "updates").apply { mkdirs() }
    // Clean up APKs left from earlier versions so cache does not pile up.
    dir.listFiles()?.forEach { if (it.name != "ImageTools-$safeTag.apk") runCatching { it.delete() } }
    val target = File(dir, "ImageTools-$safeTag.apk")
    val part = File(dir, "ImageTools-$safeTag.apk.part")
    part.delete()
    target.delete()

    val req = Request.Builder()
        .url(url)
        .header("Accept", "application/octet-stream")
        .header("User-Agent", "ImageTools-Android/$APP_VERSION")
        .build()

    try {
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val raw = try {
                    resp.body?.string()?.replace(Regex("\\s+"), " ")?.take(400).orEmpty()
                } catch (_: Exception) { "" }
                throw IOException(
                    "APK download failed: HTTP ${resp.code} ${resp.message}" +
                        if (raw.isNotBlank()) " - $raw" else ""
                )
            }
            val body = resp.body ?: throw IOException("APK download returned no body")
            val total = body.contentLength().takeIf { it > 0 } ?: release.apkSize
            var done = 0L
            var lastNotify = 0L
            withContext(Dispatchers.Main) { onProgress(0L, total) }
            body.byteStream().use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastNotify >= 120) {
                            lastNotify = now
                            withContext(Dispatchers.Main) { onProgress(done, total) }
                        }
                    }
                    out.flush()
                }
            }
            if (done < 1024L) throw IOException("Downloaded APK is unexpectedly small ($done bytes)")
            val magic = ByteArray(2)
            part.inputStream().use { inp -> inp.read(magic) }
            if (magic[0] != 'P'.code.toByte() || magic[1] != 'K'.code.toByte()) {
                throw IOException("Downloaded file is not a valid APK (missing ZIP header)")
            }
            withContext(Dispatchers.Main) { onProgress(done, if (total > 0) total else done) }
        }
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        target
    } catch (e: Exception) {
        runCatching { part.delete() }
        throw e
    }
}

/** True when this app is allowed to launch the system package installer. */
fun canInstallApks(context: Context): Boolean =
    context.packageManager.canRequestPackageInstalls()

/** Intent for the system screen where the user allows "Install unknown
 *  apps" for this app (needed once on Android 8+ before an in-app update can
 *  install). Prefers the per-app toggle and falls back to app details. */
fun installPermissionIntent(context: Context): Intent {
    val pkg = Uri.parse("package:${context.packageName}")
    val primary = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg)
    val resolved = runCatching { primary.resolveActivity(context.packageManager) }.getOrNull()
    return if (resolved != null) primary
    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
}

/** Hands the downloaded APK to the system installer. The APK is signed with
 *  the same persistent release key as the installed app, so when its
 *  versionCode is higher Android updates the app in place and keeps data. */
fun installApk(context: Context, apk: File): Boolean {
    if (!apk.exists()) {
        LogStore.log("Update install failed: APK file is missing (${apk.absolutePath})", "ERROR")
        return false
    }
    if (!canInstallApks(context)) {
        LogStore.log("Install permission not granted yet - allow \"Install unknown apps\" for Image Tools", "ERROR")
        return false
    }
    return try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
        LogStore.log("System installer opened for ${apk.name}")
        true
    } catch (e: Exception) {
        LogStore.logError("Opening system installer failed", e)
        false
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    return when {
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
