package com.dynched.winlosedraw

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Release asset that belongs to the phone app. */
const val UPDATE_ASSET = "app-debug.apk"

/** A GitHub release that has a newer build of this app. */
data class UpdateRelease(
    val versionCode: Long,
    val versionName: String,
    val tag: String,
    val apkUrl: String,
    val apkSize: Long
)

/**
 * Checks the public GitHub Releases of the project for a newer build of this
 * app, downloads the APK for this device and opens the Android install screen.
 * Listener calls are always posted to the main thread. Call [shutdown] when
 * the screen goes away for good.
 */
class AppUpdater(
    context: Context,
    private val assetName: String,
    private val listener: Listener
) {
    interface Listener {
        fun onUpdateChecking()
        fun onUpdateAvailable(release: UpdateRelease, currentVersionName: String)
        fun onUpdateUpToDate(currentVersionName: String)
        fun onUpdateDownloading(release: UpdateRelease)
        fun onUpdateInstalling()
        fun onUpdateNeedsPermission(message: String)
        fun onUpdateError(message: String)
    }

    companion object {
        const val REPO = "dynched-networks/win-lose-draw"
        private const val INFO_ASSET = "update.json"
        private const val RELEASES_URL =
            "https://api.github.com/repos/$REPO/releases?per_page=20"
        private const val USER_AGENT = "WinLoseDraw-Updater"
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()

    /** Check GitHub Releases for a newer build. */
    fun check() {
        post { listener.onUpdateChecking() }
        worker.execute {
            try {
                val release = findNewerRelease()
                val current = currentVersionName()
                if (release == null) {
                    post { listener.onUpdateUpToDate(current) }
                } else {
                    post { listener.onUpdateAvailable(release, current) }
                }
            } catch (e: Exception) {
                val message = "Could not check for updates. ${reason(e)}"
                post { listener.onUpdateError(message) }
            }
        }
    }

    /** Download [release]'s APK for this device and open the install screen. */
    fun downloadAndInstall(release: UpdateRelease) {
        worker.execute {
            if (!appContext.packageManager.canRequestPackageInstalls()) {
                post {
                    val opened = openUnknownSourcesSettings()
                    listener.onUpdateNeedsPermission(
                        if (opened) {
                            "Allow installs from this app in the screen that just opened, then tap Update again."
                        } else {
                            "Allow installs from this app in the device settings (unknown sources), then tap Update again."
                        }
                    )
                }
                return@execute
            }
            post { listener.onUpdateDownloading(release) }
            try {
                val file = downloadApk(release)
                post {
                    try {
                        openInstaller(file)
                        listener.onUpdateInstalling()
                    } catch (e: Exception) {
                        listener.onUpdateError("Could not open the install screen. ${reason(e)}")
                    }
                }
            } catch (e: Exception) {
                post { listener.onUpdateError("Download failed. ${reason(e)}") }
            }
        }
    }

    /** Stop the worker thread when the screen is gone for good. */
    fun shutdown() {
        worker.shutdownNow()
    }

    private fun currentVersionName(): String =
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName ?: "?"

    private fun installedVersionCode(): Long {
        val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        return PackageInfoCompat.getLongVersionCode(info)
    }

    /**
     * Releases are listed newest first and the version code grows with every
     * CI run. Only releases that carry both this app's APK and update.json
     * count, so releases made before the update feature are skipped.
     */
    private fun findNewerRelease(): UpdateRelease? {
        val releases = JSONArray(getText(RELEASES_URL))
        val installed = installedVersionCode()
        for (i in 0 until releases.length()) {
            val rel = releases.optJSONObject(i) ?: continue
            if (rel.optBoolean("draft")) continue
            val assets = rel.optJSONArray("assets") ?: continue
            var apk: JSONObject? = null
            var info: JSONObject? = null
            for (j in 0 until assets.length()) {
                val asset = assets.optJSONObject(j) ?: continue
                when (asset.optString("name")) {
                    assetName -> apk = asset
                    INFO_ASSET -> info = asset
                }
            }
            if (apk == null || info == null) continue
            val meta = JSONObject(getText(info.optString("browser_download_url")))
            val code = meta.optLong("versionCode", 0L)
            if (code <= 0L) continue
            if (code <= installed) return null
            return UpdateRelease(
                versionCode = code,
                versionName = meta.optString("versionName"),
                tag = meta.optString("tag", rel.optString("tag_name")),
                apkUrl = apk.optString("browser_download_url"),
                apkSize = apk.optLong("size")
            )
        }
        return null
    }

    private fun getText(url: String): String {
        val conn = open(url, "application/vnd.github+json")
        try {
            val code = conn.responseCode
            if (code != 200) {
                throw IOException(
                    if (code == 404) "GitHub returned 404. The repository may not be public."
                    else "GitHub returned HTTP $code."
                )
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String, accept: String? = null): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            if (accept != null) setRequestProperty("Accept", accept)
        }

    private fun downloadApk(release: UpdateRelease): File {
        val dir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, assetName)
        if (file.exists()) file.delete()
        val conn = open(release.apkUrl)
        try {
            val code = conn.responseCode
            if (code != 200) throw IOException("GitHub returned HTTP $code.")
            conn.inputStream.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
        } finally {
            conn.disconnect()
        }
        if (!file.exists() || file.length() == 0L) {
            throw IOException("The downloaded APK is empty.")
        }
        return file
    }

    private fun openInstaller(file: File) {
        val uri = FileProvider.getUriForFile(appContext, appContext.packageName + ".updates", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(intent)
    }

    /** Open the "install unknown apps" screen for this app, if the device has one. */
    private fun openUnknownSourcesSettings(): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun post(block: () -> Unit) {
        mainHandler.post(block)
    }

    private fun reason(e: Exception): String = e.message ?: e.javaClass.simpleName
}
