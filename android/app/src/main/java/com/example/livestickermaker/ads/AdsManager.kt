package com.example.livestickermaker.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Handles everything about ads: the consent message (Europe/UK), starting
 * Google's ad service, and showing the full-screen ad.
 */
object AdsManager {
    private const val TAG = "AdsManager"

    private val _canShowAds = MutableStateFlow(false)
    /** True once ads are allowed and Google's ad service has started. */
    val canShowAds: StateFlow<Boolean> = _canShowAds.asStateFlow()

    private val _privacyOptionsRequired = MutableStateFlow(false)
    /** True for people who must be able to change their ad choices later. */
    val privacyOptionsRequired: StateFlow<Boolean> = _privacyOptionsRequired.asStateFlow()

    private val adsStarted = AtomicBoolean(false)
    private var consentInformation: ConsentInformation? = null
    private var fullScreenAd: InterstitialAd? = null
    private var isLoadingFullScreenAd = false
    private var stickersMade = 0
    private var rewardedAd: RewardedAd? = null
    private var isLoadingRewardedAd = false
    private var lastRewardedAdAt = 0L

    /** Call from the main screen when the app opens. */
    fun start(activity: Activity) {
        val consent = UserMessagingPlatform.getConsentInformation(activity)
        consentInformation = consent
        consent.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                    if (formError != null) Log.w(TAG, "Consent form: ${formError.message}")
                    _privacyOptionsRequired.value = consent.privacyOptionsRequirementStatus ==
                        ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                    if (consent.canRequestAds()) startGoogleAds(activity)
                }
            },
            { error ->
                Log.w(TAG, "Consent update failed: ${error.message}")
                if (consent.canRequestAds()) startGoogleAds(activity)
            },
        )
        // If consent was already given on an earlier visit, start straight away.
        if (consent.canRequestAds()) startGoogleAds(activity)
    }

    private fun startGoogleAds(activity: Activity) {
        if (!adsStarted.compareAndSet(false, true)) return
        val appContext = activity.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            MobileAds.initialize(appContext) {}
            withContext(Dispatchers.Main) {
                _canShowAds.value = true
                loadFullScreenAd(appContext)
                loadRewardedAd(appContext)
            }
        }
    }

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            if (error != null) Log.w(TAG, "Privacy options: ${error.message}")
        }
    }

    private fun loadFullScreenAd(context: Context) {
        if (!_canShowAds.value || fullScreenAd != null || isLoadingFullScreenAd) return
        isLoadingFullScreenAd = true
        InterstitialAd.load(
            context,
            AdConfig.FULL_SCREEN_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    fullScreenAd = ad
                    isLoadingFullScreenAd = false
                }

                override fun onAdFailedToLoad(adError: LoadAdError) {
                    Log.w(TAG, "Full-screen ad didn't load: ${adError.message}")
                    fullScreenAd = null
                    isLoadingFullScreenAd = false
                }
            },
        )
    }

    /**
     * Called each time someone taps "Make sticker". If it's time for an ad and
     * one is ready, shows it and waits until it's closed; otherwise returns at once.
     */
    suspend fun showFullScreenAdIfDue(activity: Activity) {
        stickersMade++
        if (!_canShowAds.value) return
        // Don't follow a "Watch Ad" video straight away with another ad.
        if (System.currentTimeMillis() - lastRewardedAdAt < 120_000) return
        val ad = fullScreenAd
        if (stickersMade % AdConfig.SHOW_FULL_SCREEN_AD_EVERY.coerceAtLeast(1) != 0 || ad == null) {
            loadFullScreenAd(activity.applicationContext)
            return
        }
        fullScreenAd = null
        suspendCancellableCoroutine { continuation ->
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    if (continuation.isActive) continuation.resume(Unit)
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    Log.w(TAG, "Full-screen ad couldn't show: ${adError.message}")
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
            ad.show(activity)
        }
        loadFullScreenAd(activity.applicationContext) // get the next one ready
    }

    // MARK: "Watch Ad" (rewarded) video

    private fun loadRewardedAd(context: Context) {
        if (!_canShowAds.value || rewardedAd != null || isLoadingRewardedAd) return
        isLoadingRewardedAd = true
        RewardedAd.load(
            context,
            AdConfig.REWARDED_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    isLoadingRewardedAd = false
                }

                override fun onAdFailedToLoad(adError: LoadAdError) {
                    Log.w(TAG, "Rewarded ad didn't load: ${adError.message}")
                    rewardedAd = null
                    isLoadingRewardedAd = false
                }
            },
        )
    }

    /**
     * Shows the "Watch Ad" video. Returns true if the person watched long enough
     * to earn the reward, false if they closed it early or no ad was available.
     */
    suspend fun showRewardedAd(activity: Activity): Boolean {
        val ad = rewardedAd
        if (!_canShowAds.value || ad == null) {
            loadRewardedAd(activity.applicationContext)
            return false
        }
        rewardedAd = null
        var earned = false
        suspendCancellableCoroutine { continuation ->
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    if (continuation.isActive) continuation.resume(Unit)
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    Log.w(TAG, "Rewarded ad couldn't show: ${adError.message}")
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
            ad.show(activity) { earned = true }
        }
        lastRewardedAdAt = System.currentTimeMillis()
        loadRewardedAd(activity.applicationContext)
        return earned
    }
}
