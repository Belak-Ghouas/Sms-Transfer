package com.sms.pipe.view

import android.util.Log
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.sms.pipe.SmsTransferApp
import kotlinx.coroutines.launch

internal class BannerAdController(
    private val activity: AppCompatActivity,
    private val widthView: View,
    private val container: FrameLayout,
    private val adUnitId: String,
    private val canRequestAds: () -> Boolean,
    private val onVisibilityChanged: (Boolean) -> Unit
) : DefaultLifecycleObserver {
    private val gate = AdRequestGate()
    private var adView: AdView? = null

    init {
        activity.lifecycle.addObserver(this)
    }

    fun start() {
        if (activity.isFinishing || activity.isDestroyed) return
        val requestVersion = gate.begin(canRequestAds()) ?: return
        activity.lifecycleScope.launch {
            (activity.application as SmsTransferApp).mobileAdsInitialization.await()
            widthView.doOnLayout {
                if (gate.isCurrent(requestVersion) && adView == null &&
                    !activity.isFinishing && !activity.isDestroyed && canRequestAds()) {
                    load()
                }
            }
        }
    }

    private fun load() {
        val width = (widthView.width / activity.resources.displayMetrics.density).toInt()
        if (width <= 0) {
            Log.e("AdMob", "Cannot load banner: container has no usable width")
            gate.reset()
            return
        }
        val banner = AdView(activity)
        banner.adUnitId = adUnitId
        banner.setAdSize(AdSize.getLargeAnchoredAdaptiveBannerAdSize(activity, width))
        banner.adListener = object : AdListener() {
            override fun onAdLoaded() {
                if (adView !== banner || activity.isFinishing || activity.isDestroyed) return
                container.isVisible = true
                onVisibilityChanged(true)
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                if (adView !== banner) return
                Log.w("AdMob", "Banner failed (${error.code}): ${error.message}")
                container.isVisible = false
                onVisibilityChanged(false)
            }
        }
        adView = banner
        container.addView(banner)
        banner.loadAd(AdRequest.Builder().build())
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            banner.pause()
        }
    }

    fun clear() {
        gate.reset()
        container.removeAllViews()
        adView?.destroy()
        adView = null
        container.isVisible = false
        onVisibilityChanged(false)
    }

    override fun onResume(owner: LifecycleOwner) {
        adView?.resume()
    }

    override fun onPause(owner: LifecycleOwner) {
        adView?.pause()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        clear()
    }
}

internal class AdRequestGate {
    private var started = false
    private var version = 0

    fun begin(canRequestAds: Boolean): Int? {
        if (!canRequestAds || started) return null
        started = true
        return version
    }

    fun isCurrent(requestVersion: Int): Boolean = started && requestVersion == version

    fun reset() {
        started = false
        version++
    }
}
