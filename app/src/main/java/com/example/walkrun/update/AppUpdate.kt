package com.example.walkrun.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import com.example.walkrun.BuildConfig
import com.example.walkrun.WalkRunApp
import com.example.walkrun.util.t
import com.google.android.gms.tasks.Task
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A version newer than the installed one. [name]: for example "1.2"; null when the store does not tell. */
data class NewVersion(val id: String, val name: String?, val url: String)

/**
 * Looks for a newer version of the app and opens the place to get it. Nothing is installed by the app itself.
 *
 * - The Play build asks Google Play, because Play apps must be updated by Play.
 * - The build installed from an APK file asks for the latest release on GitHub. The release is made by the
 *   "Build APK" workflow, only when the APK is signed with the permanent key, so it can update the installed app.
 */
object AppUpdate {
    private const val TAG = "AppUpdate"
    private const val REPO = "gadinassi/WalkRun"
    private const val LATEST_API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val RELEASES_PAGE = "https://github.com/$REPO/releases/latest"
    private const val PLAY_PAGE = "https://play.google.com/store/apps/details?id=com.gadinassi.walkrun"
    private const val CHECK_GAP_MS = 12 * 3600_000L

    /** This copy of the app, for example "1.1 (2)". */
    const val INSTALLED = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    sealed interface Result {
        data class Available(val version: NewVersion) : Result
        data object UpToDate : Result
        /** No internet, or the server did not answer. */
        data object Failed : Result
    }

    /** The automatic check: at most once in [CHECK_GAP_MS]. A failed check is tried again the next time. */
    suspend fun checkIfDue(app: WalkRunApp) {
        val since = System.currentTimeMillis() - app.settings.updateChecked.first()
        if (since in 0 until CHECK_GAP_MS) return
        check(app)
    }

    /** Checks now, and saves the result for the home screen. */
    suspend fun check(app: WalkRunApp): Result {
        val result = try {
            if (BuildConfig.DEBUG) checkGitHub() else checkPlay(app)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Update check failed", e)
            Result.Failed
        }
        when (result) {
            is Result.Available -> app.settings.saveUpdateCheck(result.version)
            Result.UpToDate -> app.settings.saveUpdateCheck(null)
            Result.Failed -> Unit
        }
        return result
    }

    private suspend fun checkGitHub(): Result = withContext(Dispatchers.IO) {
        val c = URL(LATEST_API).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "WalkRun/${BuildConfig.VERSION_NAME}")
        try {
            when (c.responseCode) {
                200 -> parse(c.inputStream.bufferedReader().use { it.readText() }, BuildConfig.VERSION_NAME)
                    ?.let { Result.Available(it) } ?: Result.UpToDate
                404 -> Result.UpToDate // No version was published yet.
                else -> Result.Failed
            }
        } finally {
            c.disconnect()
        }
    }

    private suspend fun checkPlay(context: Context): Result {
        val info = AppUpdateManagerFactory.create(context).appUpdateInfo.await()
        return if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE)
            Result.Available(NewVersion("play-${info.availableVersionCode()}", null, PLAY_PAGE))
        else Result.UpToDate
    }

    /** The release in GitHub's answer, when it is newer than [installed]. The link goes straight to its APK file. */
    fun parse(json: String, installed: String): NewVersion? {
        val release = JSONObject(json)
        val name = release.optString("tag_name").trim().removePrefix("v")
        if (!isNewer(name, installed)) return null
        val assets = release.optJSONArray("assets")
        val apk = (0 until (assets?.length() ?: 0))
            .map { assets!!.getJSONObject(it).optString("browser_download_url") }
            .firstOrNull { it.startsWith("https://github.com/$REPO/", ignoreCase = true) && it.endsWith(".apk") }
        return NewVersion(name, name, apk ?: RELEASES_PAGE)
    }

    /** Compares by the numbers, so "1.10" is newer than "1.9", and "1.1" is the same as "1.1.0". */
    fun isNewer(candidate: String, installed: String): Boolean {
        val a = numbers(candidate) ?: return false
        val b = numbers(installed) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (d != 0) return d > 0
        }
        return false
    }

    /** Null when the text is not a version like "1.2" or "1.2.3". */
    private fun numbers(version: String): List<Int>? {
        val parts = version.split('.').map { it.toIntOrNull() }
        return if (parts.any { it == null }) null else parts.filterNotNull()
    }

    /** Opens the APK download in the browser, or the Google Play page. */
    fun open(context: Context, version: NewVersion) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(version.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, t("לא נמצא דפדפן. הכתובת: ${version.url}", "No browser found. The address: ${version.url}"), Toast.LENGTH_LONG).show()
        }
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
        addOnCanceledListener { c.cancel() }
    }
}
