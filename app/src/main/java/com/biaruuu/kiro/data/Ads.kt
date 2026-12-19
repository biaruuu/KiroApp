package com.biaruuu.kiro.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import com.biaruuu.kiro.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * Google AdMob, to help pay for the app and its servers.
 *
 * One full-screen ad may appear right BEFORE an episode starts playing. Never during playback, never in a watch
 * party, the developer account only ever sees Google's labelled test ad. The first start of each session is free, then at most one ad every
 * [GAP_MS]. If no ad is ready the video simply starts: ads never make anyone wait.
 *
 * The consent form (UMP) is shown where the law asks for it (EEA/UK). Profiles marked under 18 get
 * child-appropriate ad settings; under 13 are treated as child-directed.
 */
object Ads {
    private const val GAP_MS = 6 * 60_000L
    private val main = Handler(Looper.getMainLooper())

    private var started = false
    private var initialised = false
    private var loading = false
    private var ad: InterstitialAd? = null
    private var shownAt = 0L
    private var starts = 0
    private var adIsTest = false
    private const val TEST_UNIT = "ca-app-pub-3940256099942544/1033173712"

    fun start(activity: Activity) {
        if (started) return
        started = true
        try {
            val info = UserMessagingPlatform.getConsentInformation(activity)
            info.requestConsentInfoUpdate(
                activity, ConsentRequestParameters.Builder().build(),
                {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { if (info.canRequestAds()) init(activity) }
                },
                { if (info.canRequestAds()) init(activity) },
            )
            if (info.canRequestAds()) init(activity) // returning users: no need to wait for the form check
        } catch (_: Exception) { }
    }

    private fun init(context: Context) {
        if (initialised) return
        initialised = true
        try {
            MobileAds.initialize(context.applicationContext) { main.post { load(context.applicationContext) } }
        } catch (_: Exception) { initialised = false }
    }

    private fun configure() {
        val age = Household.active.value.rating
        val config = RequestConfiguration.Builder()
            .setTagForChildDirectedTreatment(
                if (age < 13) RequestConfiguration.TAG_FOR_CHILD_DIRECTED_TREATMENT_TRUE
                else RequestConfiguration.TAG_FOR_CHILD_DIRECTED_TREATMENT_UNSPECIFIED,
            )
            .setTagForUnderAgeOfConsent(
                if (age < 18) RequestConfiguration.TAG_FOR_UNDER_AGE_OF_CONSENT_TRUE
                else RequestConfiguration.TAG_FOR_UNDER_AGE_OF_CONSENT_UNSPECIFIED,
            )
            .setMaxAdContentRating(
                when {
                    age < 13 -> RequestConfiguration.MAX_AD_CONTENT_RATING_G
                    age < 18 -> RequestConfiguration.MAX_AD_CONTENT_RATING_PG
                    else -> RequestConfiguration.MAX_AD_CONTENT_RATING_MA
                },
            )
            .build()
        MobileAds.setRequestConfiguration(config)
    }

    private fun load(context: Context) {
        if (!initialised || loading || ad != null) return
        loading = true
        try {
            configure()
            // The developer's own phone always gets Google's test ad, never the real one: tapping your own
            // real ads can get an AdMob account banned.
            val test = Rollout.isAdminNow() || BuildConfig.ADMOB_TEST
            InterstitialAd.load(
                context, if (test) TEST_UNIT else BuildConfig.ADMOB_INTERSTITIAL_ID, AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(loaded: InterstitialAd) { loading = false; ad = loaded; adIsTest = test }
                    override fun onAdFailedToLoad(error: LoadAdError) { loading = false; ad = null }
                },
            )
        } catch (_: Exception) { loading = false }
    }

    private fun activityOf(context: Context): Activity? {
        var c: Context? = context
        while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
        return null
    }

    /** Runs [go] right away, or after a full-screen ad if one is due and ready. [go] runs exactly once. */
    fun beforePlayback(context: Context, go: () -> Unit) {
        val activity = activityOf(context)
        starts++
        val admin = Rollout.isAdminNow()
        // Admin: a real ad that loaded before the account was recognised is dropped for a test one.
        if (admin && ad != null && !adIsTest) { ad = null }
        val ready = ad
        // The developer sees a test ad on every start (after 30 s) so it can be checked; everyone else follows the normal rules.
        val due = System.currentTimeMillis() - shownAt >= (if (admin) 30_000L else GAP_MS)
        val allowed = (admin || starts > 1) && due && ready != null && activity != null &&
            WatchParty.session.value == null
        if (!allowed) {
            if (ready == null) activity?.let { load(it.applicationContext) }
            go(); return
        }
        var done = false
        fun finish() { if (!done) { done = true; go() } }
        ready!!.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { ad = null; finish(); load(activity!!.applicationContext) }
            override fun onAdFailedToShowFullScreenContent(error: AdError) { ad = null; finish(); load(activity!!.applicationContext) }
        }
        shownAt = System.currentTimeMillis()
        try { ready.show(activity!!) } catch (_: Exception) { ad = null; finish() }
    }
}
