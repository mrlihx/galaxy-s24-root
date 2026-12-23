package com.roottimer.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

data class UpdateInfo(
    val tagName: String,
    val version: String,
    val releaseName: String,
    val notes: String,
    val releaseUrl: String,
)

enum class UpdateErrorKind {
    NETWORK,
    RATE_LIMIT,
    HTTP,
    PARSE,
    UNSUPPORTED_VERSION,
    UNKNOWN,
}

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateCheckResult
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    data class Failed(val kind: UpdateErrorKind, val detail: String? = null) : UpdateCheckResult
}

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateUiState
    data class Available(val info: UpdateInfo) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

/**
 * Checks the latest GitHub Release for a newer app version.
 *
 * Runs blocking network I/O; call from a background thread.
 */
object UpdateChecker {
    const val API_LATEST_RELEASE =
        "https://api.github.com/repos/mrlihx/galaxy-s24-root/releases/latest"
    const val RELEASES_PAGE =
        "https://github.com/mrlihx/galaxy-s24-root/releases"
    private const val RELEASES_PREFIX =
        "https://github.com/mrlihx/galaxy-s24-root/releases"

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000

    private class HttpStatusException(
        val kind: UpdateErrorKind,
        detail: String,
    ) : Exception(detail)

    fun check(
        currentVersion: String,
        apiUrl: String = API_LATEST_RELEASE,
    ): UpdateCheckResult {
        if (parseVersion(currentVersion) == null) {
            return UpdateCheckResult.Failed(UpdateErrorKind.UNSUPPORTED_VERSION, currentVersion)
        }
        val body = try {
            fetch(apiUrl)
        } catch (e: HttpStatusException) {
            return UpdateCheckResult.Failed(e.kind, e.message)
        } catch (e: Exception) {
            return UpdateCheckResult.Failed(UpdateErrorKind.NETWORK, e.message)
        }
        return parseRelease(body, currentVersion)
    }

    /**
     * Pure parser for the GitHub `/releases/latest` JSON body. Kept public so
     * its version/asset/notes handling can be exercised without network I/O.
     */
    fun parseRelease(json: String, currentVersion: String): UpdateCheckResult {
        val current = parseVersion(currentVersion)
            ?: return UpdateCheckResult.Failed(UpdateErrorKind.UNSUPPORTED_VERSION, currentVersion)
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            return UpdateCheckResult.Failed(UpdateErrorKind.PARSE, e.message)
        }
        if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) {
            return UpdateCheckResult.Failed(UpdateErrorKind.PARSE, "draft/prerelease payload")
        }
        val tag = stringField(root, "tag_name")
        val latest = parseVersion(tag)
            ?: return UpdateCheckResult.Failed(UpdateErrorKind.PARSE, "tag_name=$tag")
        val versionLabel = tag.removePrefix("v").removePrefix("V")
        if (!isNewer(latest, current)) {
            return UpdateCheckResult.UpToDate(
                currentVersion = currentVersion,
                latestVersion = versionLabel,
            )
        }
        val releaseName = stringField(root, "name").ifEmpty { tag }
        val notes = stringField(root, "body").replace("\r\n", "\n").replace("\r", "\n")
        val releaseUrl = stringField(root, "html_url")
            .takeIf { it.startsWith(RELEASES_PREFIX) }
            ?: RELEASES_PAGE
        return UpdateCheckResult.Available(
            UpdateInfo(
                tagName = tag,
                version = versionLabel,
                releaseName = releaseName,
                notes = notes,
                releaseUrl = releaseUrl,
            )
        )
    }

    /** Parses `v3.4`, `3.4.0`, `3.4-beta` etc. into numeric components. */
    fun parseVersion(raw: String?): List<Int>? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val core = text.removePrefix("v").removePrefix("V")
        val match = Regex("^\\d+(?:\\.\\d+)*").find(core) ?: return null
        val parts = match.value.split('.').map { it.toIntOrNull() ?: return null }
        if (parts.isEmpty()) return null
        val trimmed = parts.dropLastWhile { it == 0 }
        return trimmed.ifEmpty { listOf(0) }
    }

    fun isNewer(latest: List<Int>, current: List<Int>): Boolean {
        val size = maxOf(latest.size, current.size)
        for (i in 0 until size) {
            val l = latest.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    private fun stringField(obj: JSONObject, key: String): String =
        if (obj.isNull(key)) "" else obj.optString(key, "").trim()

    private fun fetch(apiUrl: String): String {
        val connection = URI(apiUrl).toURL().openConnection() as? HttpURLConnection
            ?: throw HttpStatusException(UpdateErrorKind.PARSE, "non-http url")
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "GalaxyS24SeriesRoot-Android")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            val code = connection.responseCode
            if (code == 403 || code == 429) {
                throw HttpStatusException(UpdateErrorKind.RATE_LIMIT, "HTTP $code")
            }
            if (code !in 200..299) {
                throw HttpStatusException(UpdateErrorKind.HTTP, "HTTP $code")
            }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
