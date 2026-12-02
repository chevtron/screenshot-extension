package com.example.livestickermaker.ads

/**
 * All the ad settings in one place.
 *
 * These are Google's TEST ad codes: they show sample ads and pay nothing.
 * Before publishing, replace them with your own codes from the AdMob website
 * (Apps → your app → Ad units). Also replace the app ID in AndroidManifest.xml.
 */
object AdConfig {
    /** The banner at the bottom of the screen. */
    const val BANNER_AD_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"

    /** The full-screen ad shown while a sticker is being made. */
    const val FULL_SCREEN_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"

    /** The "Watch Ad" video that unlocks unlimited stickers for the rest of the day. */
    const val REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"

    /** Show the full-screen ad every Nth sticker. 1 = every time, 2 = every other time, … */
    const val SHOW_FULL_SCREEN_AD_EVERY = 2
}
