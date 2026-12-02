package com.example.livestickermaker.ads

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView

/** A banner ad that fills the width of the screen. Shows nothing until ads are allowed. */
@Composable
fun BannerAd(modifier: Modifier = Modifier) {
    val canShowAds by AdsManager.canShowAds.collectAsStateWithLifecycle()
    if (!canShowAds) return

    BoxWithConstraints(modifier.fillMaxWidth().navigationBarsPadding()) {
        val widthDp = maxWidth.value.toInt()
        val context = LocalContext.current
        // A new banner is made if the width changes (for example, the phone is rotated).
        key(widthDp) {
            val adView = remember {
                AdView(context).apply {
                    adUnitId = AdConfig.BANNER_AD_UNIT_ID
                    setAdSize(AdSize.getLargeAnchoredAdaptiveBannerAdSize(context, widthDp))
                    loadAd(AdRequest.Builder().build())
                }
            }
            DisposableEffect(adView) { onDispose { adView.destroy() } }
            AndroidView(factory = { adView }, modifier = Modifier.fillMaxWidth())
        }
    }
}
