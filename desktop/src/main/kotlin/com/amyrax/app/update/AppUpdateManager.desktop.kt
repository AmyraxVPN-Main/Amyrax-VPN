package com.amyrax.app.update

import android.content.Context
import com.amyrax.desktop.runtime.Explorer
import com.amyrax.desktop.runtime.SafeFiles
import com.amyrax.desktop.system.OwnPackage
import com.amyrax.desktop.system.OwnSystem
import com.amyrax.app.BuildConfig
import com.amyrax.app.core.Brand
import java.io.File
import java.net.HttpURLConnection
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class AppRelease(
    val version: String,
    val tagName: String,
    val title: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val releaseUrl: String,
    val size: Long = 0L,
    val sha256: String = "",
)

internal sealed interface UpdateCheckResult {
    data object Current : UpdateCheckResult
    data class Available(val release: AppRelease) : UpdateCheckResult
}

internal sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data object UpToDate : UpdateUiState
    data class Available(val release: AppRelease) : UpdateUiState
    data class Downloading(val release: AppRelease, val progress: Int?) : UpdateUiState
    data class Ready(val release: AppRelease, val fileName: String) : UpdateUiState
    data class Error(val message: String, val release: AppRelease? = null) : UpdateUiState
}

internal class AppUpdateManager(private val context: Context) {
    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val release = ReleaseFeed.latest(openers())?.let(::parseRelease)
        if (release != null && isVersionNewer(release.version, BuildConfig.VERSION_NAME)) {
            UpdateCheckResult.Available(release)
        } else {
            UpdateCheckResult.Current
        }
    }

    suspend fun downloadUpdate(release: AppRelease, onProgress: (Int?) -> Unit): String {
        val folder = Explorer.downloads()
        val file = downloadUpdateTo(folder, release, onProgress, routes = openers())
        Explorer.show(file)
        return file.name
    }

    private fun openers(): List<UpdateOpener> = currentUpdateRoutes(context).map { route ->
        { address: String -> openUpdateConnection(address, route, USER_AGENT) }
    }

    companion object {
        private val USER_AGENT = "AmyraxVPN-${OwnSystem.NAME}/${BuildConfig.VERSION_NAME}"

        internal fun open(address: String): HttpURLConnection =
            openUpdateConnection(address, UpdateRoute.DIRECT, USER_AGENT)
    }
}

internal fun parseRelease(root: JSONObject): AppRelease? {
    val tagName = root.getString("tag_name")
    val version = extractVersion(tagName)
        ?: extractVersion(root.optString("name"))
        ?: error("The latest release has no readable version")
    val assets = root.getJSONArray("assets").let { list -> (0 until list.length()).map(list::getJSONObject) }
    val file = OwnPackage.TYPES.firstNotNullOfOrNull { type ->
        assets.firstOrNull { it.optString("name").equals("${Brand.FILE_PREFIX}-$version-${OwnPackage.SUFFIX}.$type", ignoreCase = true) }
    } ?: return null
    return AppRelease(
        version = version,
        tagName = tagName,
        title = root.optString("name").ifBlank { "${Brand.NAME} $version" },
        notes = root.optString("body"),
        apkName = file.getString("name"),
        apkUrl = file.getString("browser_download_url"),
        releaseUrl = root.getString("html_url"),
        size = file.optLong("size"),
        sha256 = file.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:").orEmpty(),
    )
}

private val SAVED_PART =
    Regex("${Brand.FILE_PREFIX}-.+-${OwnPackage.SUFFIX}\\.(${OwnPackage.TYPES.joinToString("|") { Regex.escape(it) }})\\.part(\\.info)?", RegexOption.IGNORE_CASE)

internal suspend fun downloadUpdateTo(
    folder: File,
    release: AppRelease,
    onProgress: (Int?) -> Unit,
    open: (String) -> HttpURLConnection = AppUpdateManager::open,
    routes: List<(String) -> HttpURLConnection> = listOf(open),
    pauseMs: (Int) -> Long = ::updateRetryPauseMs,
): File = withContext(Dispatchers.IO) {
    require(release.apkUrl.startsWith("https://", ignoreCase = true)) { "The release file does not use HTTPS" }
    folder.mkdirs()
    val target = File(folder, release.apkName)
    val partial = File(folder, "${release.apkName}.part")
    // The part of an older version is of no use any more.
    folder.listFiles()
        ?.filter { SAVED_PART.matches(it.name) && !it.name.startsWith(partial.name, ignoreCase = true) }
        ?.forEach { it.delete() }
    suspend fun report(progress: Int?) = withContext(Dispatchers.Main.immediate) { onProgress(progress) }

    report(0)
    val checkAndMove: suspend () -> Unit = {
        try {
            check(release.sha256.isEmpty() || sha256Of(partial).equals(release.sha256, ignoreCase = true)) {
                "Downloaded file is damaged"
            }
            SafeFiles.move(partial, target)
        } finally {
            discardPartial(partial)
        }
    }
    downloadWithResume(release.apkUrl, partial, release.size, routes, pauseMs, whenComplete = checkAndMove) { report(it) }
    target
}

internal fun isVersionNewer(candidate: String, current: String): Boolean {
    val candidateParts = versionParts(candidate)
    val currentParts = versionParts(current)
    if (candidateParts.isEmpty() || currentParts.isEmpty()) return false
    for (index in 0 until max(candidateParts.size, currentParts.size)) {
        val candidatePart = candidateParts.getOrElse(index) { 0 }
        val currentPart = currentParts.getOrElse(index) { 0 }
        if (candidatePart != currentPart) return candidatePart > currentPart
    }
    return false
}

private fun versionParts(raw: String): List<Int> =
    extractVersion(raw)?.split('.')?.mapNotNull(String::toIntOrNull).orEmpty()

private fun extractVersion(raw: String): String? =
    Regex("\\d+(?:\\.\\d+)+").find(raw)?.value
