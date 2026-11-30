package com.example.walkrun.ads

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.walkrun.BuildConfig
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.tracking.TrackingStore
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One Google ad when the app is opened (app open ad).
 *
 * - No ads (and no consent form) in the first [FREE_DAYS] days after the app is installed.
 * - First the Google consent form, only where the law asks for one (EU, UK...).
 * - Not during a workout, not when the app is opened by the widget ▶ to start one.
 * - At most once in [MIN_GAP_MS], so going back and forth does not show it again and again.
 * - When the ad does not load within [LOAD_TIMEOUT_MS], it is skipped: the app never waits for it.
 */
object StartAd {
    private const val TAG = "StartAd"
    private const val MIN_GAP_MS = 30 * 60_000L
    /** Days after the first install without ads. An update does not restart them; a new install does. */
    const val FREE_DAYS = 20
    private const val LOAD_TIMEOUT_MS = 4_000L
    private const val PREFS = "ads"
    private const val KEY_LAST = "last_shown"

    private val mobileAdsStarted = AtomicBoolean(false)

    fun consent(context: Context): ConsentInformation = UserMessagingPlatform.getConsentInformation(context)

    /** True when the settings should offer "ad privacy options" (a consent form was shown here). */
    fun privacyOptionsRequired(context: Context): Boolean =
        consent(context).privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { e -> e?.let { Log.w(TAG, "Privacy form: ${it.message}") } }
    }

    private fun due(context: Context): Boolean {
        val last = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST, 0L)
        return System.currentTimeMillis() - last >= MIN_GAP_MS
    }

    private fun markShown(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()

    /** True while the app is younger than [FREE_DAYS] days on this phone. */
    fun inFreePeriod(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val installed = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime }
            .getOrDefault(now)
        return isFree(installed, now)
    }

    fun isFree(installedMs: Long, now: Long): Boolean = now - installedMs < FREE_DAYS * 24L * 3600_000L

    private fun workoutActive() = TrackingStore.state.value.status != TrackingStatus.IDLE

    /** Called once when the app is opened (not on screen rotation). [skip]: opened by the widget to start a workout. */
    fun onAppOpened(activity: Activity, skip: Boolean) {
        if (skip || workoutActive() || inFreePeriod(activity) || !due(activity)) return
        val info = consent(activity)
        info.requestConsentInfoUpdate(
            activity, ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { e ->
                    e?.let { Log.w(TAG, "Consent form: ${it.message}") }
                    if (info.canRequestAds()) loadAndShow(activity)
                }
            },
            { e -> Log.w(TAG, "Consent update: ${e.message}") }
        )
        // Consent given in an earlier session: no need to wait for the update.
        if (info.canRequestAds()) loadAndShow(activity)
    }

    private val loading = AtomicBoolean(false)

    private fun loadAndShow(activity: Activity) {
        if (!loading.compareAndSet(false, true)) return
        if (mobileAdsStarted.compareAndSet(false, true)) MobileAds.initialize(activity.applicationContext)
        val started = SystemClock.elapsedRealtime()
        AppOpenAd.load(
            activity, BuildConfig.AD_UNIT_APP_OPEN, AdRequest.Builder().build(),
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    loading.set(false)
                    val late = SystemClock.elapsedRealtime() - started > LOAD_TIMEOUT_MS
                    if (late || workoutActive() || activity.isFinishing || activity.isDestroyed) return
                    ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                        override fun onAdShowedFullScreenContent() = markShown(activity)
                        override fun onAdFailedToShowFullScreenContent(e: AdError) { Log.w(TAG, "Show: ${e.message}") }
                    }
                    ad.show(activity)
                }

                override fun onAdFailedToLoad(e: LoadAdError) {
                    loading.set(false)
                    Log.w(TAG, "Load: ${e.message}")
                }
            }
        )
    }
}
