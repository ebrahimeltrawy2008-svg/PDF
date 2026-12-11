package com.studynotes.app.data.update

import android.content.Context
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A published release on GitHub, reduced to what the app needs. */
data class UpdateInfo(
    val tag: String,
    val versionName: String,
    val versionCode: Int?,
    val notes: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val pageUrl: String
)

enum class UpdateError { NO_RELEASE, NO_APK, NETWORK, DOWNLOAD, INSTALL, UNKNOWN }

class UpdateException(val error: UpdateError, message: String? = null) : Exception(message)

/** Progress of the APK download. */
sealed interface DownloadState {
    data object Idle : DownloadState
    data class Running(val bytes: Long, val total: Long) : DownloadState {
        val percent: Int
            get() = if (total > 0) ((bytes * 100) / total).toInt().coerceIn(0, 100) else 0
    }
    data class Done(val path: String) : DownloadState
}

/**
 * True when [candidate] is a newer version than [current].
 * Both are compared number by number, so 1.0.42 is newer than 1.0.7 (a plain string compare would say the opposite).
 */
fun isNewerVersion(candidate: String, current: String): Boolean {
    val left = versionNumbers(candidate)
    val right = versionNumbers(current)
    if (left.isEmpty() || right.isEmpty()) return false
    for (index in 0 until maxOf(left.size, right.size)) {
        val a = left.getOrElse(index) { 0 }
        val b = right.getOrElse(index) { 0 }
        if (a != b) return a > b
    }
    return false
}

/** "1.1.0.512" -> "1.1.0": the version proper, without the build number a tag may carry after it. */
internal fun versionCore(version: String): String = versionNumbers(version).take(3).joinToString(".")

/** "v1.0.42" -> [1, 0, 42] */
internal fun versionNumbers(version: String): List<Int> =
    version.trim()
        .removePrefix("v")
        .removePrefix("V")
        .split('.', '-', '+', '_')
        .mapNotNull { part -> part.takeWhile { it.isDigit() }.takeIf { it.isNotEmpty() }?.toIntOrNull() }

/**
 * The last number of the tag is the versionCode only for the 1.0.N line, where the build set
 * versionName "1.0.N" and versionCode N. From 1.1.0 on, the patch number counts the releases and the
 * versionCode comes from the build run, so a tag cannot state it and the version name alone decides.
 */
private fun versionCodeOf(versionName: String): Int? {
    val numbers = versionNumbers(versionName)
    return if (numbers.size == 3 && numbers[0] == 1 && numbers[1] == 0) numbers[2] else null
}

class UpdateRepository(private val context: Context) {

    suspend fun fetchLatestRelease(): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        runCatching { requestLatestRelease() }
    }

    private fun requestLatestRelease(): UpdateInfo {
        val connection = try {
            (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
        } catch (e: IOException) {
            throw UpdateException(UpdateError.NETWORK, e.message)
        }
        try {
            val code = connection.responseCode
            if (code == 404) throw UpdateException(UpdateError.NO_RELEASE, "HTTP 404")
            if (code != 200) throw UpdateException(UpdateError.NETWORK, "HTTP $code")
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            return parseRelease(body)
        } catch (e: UpdateException) {
            throw e
        } catch (e: IOException) {
            throw UpdateException(UpdateError.NETWORK, e.message)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseRelease(body: String): UpdateInfo {
        val root = try {
            JsonParser.parseString(body).asJsonObject
        } catch (e: Exception) {
            throw UpdateException(UpdateError.UNKNOWN, "Bad JSON")
        }
        val tag = root.get("tag_name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        if (tag.isEmpty()) throw UpdateException(UpdateError.NO_RELEASE, "No tag")
        val versionName = tag.removePrefix("v").removePrefix("V")

        var apkUrl: String? = null
        var apkSize = 0L
        root.getAsJsonArray("assets")?.forEach { element ->
            val asset = element.asJsonObject
            val assetName = asset.get("name")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            if (apkUrl == null && assetName.endsWith(".apk", ignoreCase = true)) {
                apkUrl = asset.get("browser_download_url")?.takeIf { !it.isJsonNull }?.asString
                apkSize = asset.get("size")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
            }
        }
        val downloadUrl = apkUrl ?: throw UpdateException(UpdateError.NO_APK, "No APK asset")

        return UpdateInfo(
            tag = tag,
            versionName = versionName,
            versionCode = versionCodeOf(versionName),
            notes = root.get("body")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
            apkUrl = downloadUrl,
            apkSizeBytes = apkSize,
            pageUrl = root.get("html_url")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        )
    }

    /** Downloads the APK into the app's own external folder and returns the finished file. */
    suspend fun downloadApk(info: UpdateInfo, onProgress: (Long, Long) -> Unit): File =
        withContext(Dispatchers.IO) {
            val folder = File(context.getExternalFilesDir(null) ?: context.cacheDir, UPDATE_DIR).apply { mkdirs() }
            folder.listFiles()?.forEach { old -> if (old.isFile && old.name.endsWith(".apk")) old.delete() }
            val target = File(folder, "StudyNotes-${info.versionName}.apk")

            val connection = try {
                (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("User-Agent", USER_AGENT)
                }
            } catch (e: IOException) {
                throw UpdateException(UpdateError.NETWORK, e.message)
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) throw UpdateException(UpdateError.DOWNLOAD, "HTTP $code")
                val total = connection.contentLengthLong.takeIf { it > 0 } ?: info.apkSizeBytes
                var copied = 0L
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            onProgress(copied, total)
                        }
                    }
                }
                if (copied == 0L) throw UpdateException(UpdateError.DOWNLOAD, "Empty file")
                target
            } catch (e: UpdateException) {
                target.delete()
                throw e
            } catch (e: IOException) {
                target.delete()
                throw UpdateException(UpdateError.DOWNLOAD, e.message)
            } finally {
                connection.disconnect()
            }
        }

    private companion object {
        const val LATEST_RELEASE_URL = "https://api.github.com/repos/ebrahimeltrawy2008-svg/PDF/releases/latest"
        const val USER_AGENT = "StudyNotes-Updater"
        const val UPDATE_DIR = "updates"
    }
}
