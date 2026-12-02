package com.sms.pipe.view

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.forEach
import androidx.navigation.findNavController
import androidx.navigation.ui.setupWithNavController
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.play.core.review.ReviewManagerFactory
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.sms.pipe.R
import com.sms.pipe.SmsTransferApp
import com.sms.pipe.databinding.ActivityMainBinding
import com.sms.pipe.di.mainActivityModule
import com.sms.pipe.utils.ARG_IS_TERMS_NEED_ACCEPT
import com.sms.pipe.utils.PLAY_STORE_BASE_URL
import com.sms.pipe.view.base.BaseActivity
import com.sms.pipe.view.base.BaseBottomSheet.Companion.ARG_HEIGHT_WRAP_CONTENT
import com.sms.pipe.view.base.BaseBottomSheet.Companion.ARG_IS_CANCELLABLE
import com.sms.pipe.view.base.BaseBottomSheet.Companion.ARG_IS_DRAGGABLE
import org.greenrobot.eventbus.EventBus
import org.koin.core.module.Module
import androidx.core.net.toUri
import kotlinx.coroutines.launch


const val PERMISSION_REQUEST_CODE = 99

class MainActivity : BaseActivity<MainActivityViewModel, ActivityMainBinding>() {

    var needRefresh = false

    // The bottom navigation bar keeps itself above the system navigation bar.
    override val padsBottomInset = false
    private var isFirstTime = true
    private val consentInformation by lazy {
        UserMessagingPlatform.getConsentInformation(this)
    }
    private var consentRequested = false
    private val adRequestGate = AdRequestGate()
    private var adView: AdView? = null
    private val _adPrivacyOptionsRequired = MutableLiveData(false)
    val adPrivacyOptionsRequired: LiveData<Boolean> = _adPrivacyOptionsRequired
    private val _adPrivacyOptionsEnabled = MutableLiveData(true)
    val adPrivacyOptionsEnabled: LiveData<Boolean> = _adPrivacyOptionsEnabled

    override fun getViewModelClass() = MainActivityViewModel::class
    override fun getViewBinding() = ActivityMainBinding.inflate(layoutInflater)
    override val moduleList: List<Module> = listOf(mainActivityModule)

    private val navController by lazy {
        findNavController(R.id.nav_host_fragment_activity_main)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val navView: BottomNavigationView = binding.navView
        navView.setupWithNavController(navController)
        activityViewModel.getApplet()
        activityViewModel.refresh()
        showPrivacyPolicy()
        navController.addOnDestinationChangedListener { _, destination, _ ->
            if (destination.id != R.id.privacyPolicy && activityViewModel.didUserReadPolicy()) {
                requestAdConsent()
            }
        }
    }

    private fun requestAdConsent() {
        if (consentRequested || isFinishing || isDestroyed) return
        consentRequested = true
        consentInformation.requestConsentInfoUpdate(
            this,
            ConsentRequestParameters.Builder().build(),
            {
                if (isFinishing || isDestroyed) return@requestConsentInfoUpdate
                updateAdPrivacyOptions()
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) { error ->
                    if (isFinishing || isDestroyed) return@loadAndShowConsentFormIfRequired
                    if (error != null) {
                        Log.w("AdMob", "Consent form failed (${error.errorCode}): ${error.message}")
                    }
                    updateAdPrivacyOptions()
                    startAdsIfAllowed()
                    checkReviews()
                }
            },
            { error ->
                if (!isFinishing && !isDestroyed) {
                    Log.w("AdMob", "Consent update failed (${error.errorCode}): ${error.message}")
                    updateAdPrivacyOptions()
                    startAdsIfAllowed()
                    checkReviews()
                }
            }
        )
    }

    private fun updateAdPrivacyOptions() {
        _adPrivacyOptionsRequired.value =
            consentInformation.privacyOptionsRequirementStatus ==
                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        binding.adsSection.isVisible = binding.adContainer.isVisible
    }

    fun showAdPrivacyOptions() {
        if (_adPrivacyOptionsRequired.value != true || _adPrivacyOptionsEnabled.value != true ||
            isFinishing || isDestroyed) return
        // Stop refreshing the old banner while the user changes their choices.
        destroyBanner()
        _adPrivacyOptionsEnabled.value = false
        UserMessagingPlatform.showPrivacyOptionsForm(this) { error ->
            if (isFinishing || isDestroyed) return@showPrivacyOptionsForm
            _adPrivacyOptionsEnabled.value = true
            if (error != null) {
                Log.w("AdMob", "Privacy options failed (${error.errorCode}): ${error.message}")
                showIndefiniteSnackBar(getString(R.string.ad_privacy_error), getString(R.string.action_close))
            }
            updateAdPrivacyOptions()
            startAdsIfAllowed()
        }
    }

    private fun startAdsIfAllowed() {
        if (isFinishing || isDestroyed) return
        val requestVersion = adRequestGate.begin(consentInformation.canRequestAds()) ?: return
        lifecycleScope.launch {
            (application as SmsTransferApp).mobileAdsInitialization.await()
            binding.container.doOnLayout {
                if (adRequestGate.isCurrent(requestVersion) && adView == null &&
                    !isFinishing && !isDestroyed && consentInformation.canRequestAds()) {
                    loadBanner()
                }
            }
        }
    }

    private fun loadBanner() {
        val width = (binding.container.width / resources.displayMetrics.density).toInt()
        if (width <= 0) {
            Log.e("AdMob", "Cannot load banner: container has no usable width")
            adRequestGate.reset()
            return
        }
        val banner = AdView(this)
        banner.adUnitId = getString(R.string.admob_banner_ad_unit_id)
        banner.setAdSize(AdSize.getLargeAnchoredAdaptiveBannerAdSize(this, width))
        banner.adListener = object : AdListener() {
            override fun onAdLoaded() {
                if (adView !== banner || isFinishing || isDestroyed) return
                binding.adContainer.isVisible = true
                updateAdPrivacyOptions()
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                if (adView !== banner) return
                Log.w("AdMob", "Banner failed (${error.code}): ${error.message}")
                binding.adContainer.isVisible = false
                updateAdPrivacyOptions()
            }
        }
        adView = banner
        binding.adContainer.addView(banner)
        banner.loadAd(AdRequest.Builder().build())
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            banner.pause()
        }
    }

    private fun destroyBanner() {
        adRequestGate.reset()
        binding.adContainer.removeAllViews()
        adView?.destroy()
        adView = null
        binding.adContainer.isVisible = false
        updateAdPrivacyOptions()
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

    override fun onStart() {
        super.onStart()
        EventBus.getDefault().register(this)
    }

    override fun onStop() {
        super.onStop()
        EventBus.getDefault().unregister(this)
    }

    override fun onResume() {
        super.onResume()
        adView?.resume()
        if (needRefresh) {
            needRefresh = false
            showIndefiniteSnackBar("Need to refresh after adding you app to slack ", "refresh")
        }
    }

    override fun onPause() {
        adView?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        destroyBanner()
        super.onDestroy()
    }

    override fun initObservers() {
        super.initObservers()
        activityViewModel.refresh.observe(this) {
            binding.swiperefresh.isRefreshing = it
        }
    }

    override fun initViews() {
        binding.navView.menu.forEach {
            if (it.itemId == R.id.navigation_dashboard) {
                it.setOnMenuItemClickListener {
                    createNewApplet()
                    true
                }
            }
        }
        binding.swiperefresh.setOnRefreshListener {
            // This method performs the actual data-refresh operation.
            // The method calls setRefreshing(false) when it's finished.
            activityViewModel.refresh()
        }
    }

    private fun showPrivacyPolicy() {
        if (activityViewModel.didUserReadPolicy().not()) {
            val args = Bundle()
            args.putBoolean(ARG_IS_CANCELLABLE, false)
            args.putBoolean(ARG_IS_DRAGGABLE, false)
            args.putBoolean(ARG_IS_TERMS_NEED_ACCEPT, true)
            args.putBoolean(ARG_HEIGHT_WRAP_CONTENT, false)
            navController.navigate(R.id.action_navigation_main_to_privacyPolicy, args)
        }
    }

    private fun checkReviews() {
        if (activityViewModel.needToShowReview()) {
            BottomSheetReview().apply {
                this.onReviewClicked = ::showInAppReview
            }.show(supportFragmentManager, "BottomSheetReview")
        }

    }


    private fun showInAppReview() {
        val manager = ReviewManagerFactory.create(this)
        val request = manager.requestReviewFlow()
        request.addOnCompleteListener { task ->
            if (task.isSuccessful) {
                // We got the ReviewInfo object
                val reviewInfo = task.result ?: return@addOnCompleteListener
                val flow = manager.launchReviewFlow(this, reviewInfo)
                flow.addOnFailureListener {
                    val intent = Intent(Intent.ACTION_VIEW, PLAY_STORE_BASE_URL.toUri()).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    this.startActivity(intent)
                }
                flow.addOnSuccessListener {
                    activityViewModel.onReviewSuccess()
                }
            } else {
                // There was some problem, log or handle the error code.
                val intent = Intent(Intent.ACTION_VIEW, PLAY_STORE_BASE_URL.toUri()).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                this.startActivity(intent)
            }
        }
    }

    private fun createNewApplet() {
        navController.navigate(R.id.action_navigation_main_to_bottomSheetChooser)
    }


    private fun askPermission() {
        allPermissionsAreGranted().apply {
            if (this.isNotEmpty()) {
                ActivityCompat.requestPermissions(
                    this@MainActivity,
                    this.toTypedArray(),
                    PERMISSION_REQUEST_CODE
                )
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            PERMISSION_REQUEST_CODE -> {
                // If request is cancelled, the result arrays are empty.
                if ((grantResults.isNotEmpty() &&
                            grantResults[0] == PackageManager.PERMISSION_GRANTED)
                ) {
                    // Permission is granted. Continue the action or workflow
                    // in your app.
                } else {

                    showIndefiniteSnackBar(
                        "We don't guarantee that the application will be functional without access to Received SMS",
                        "Ok"
                    )
                    isFirstTime = false
                }
                return
            }

            else -> {
                // Ignore all other requests.
            }
        }
    }

    fun askUserPermissionWithDialog() {
        val icon = ContextCompat.getDrawable(this, R.drawable.ic_sms)
        icon?.setTint(ContextCompat.getColor(this, R.color.bar_nav_color))
        AlertDialog.Builder(this)
            .setIcon(icon)
            .setTitle(getString(R.string.sms_permission))
            .setMessage(getString(R.string.need_permission))
            .setPositiveButton("OK") { _, _ ->
                if (isFirstTime) {
                    askPermission()
                } else {
                    val intent =
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    val uri = Uri.fromParts("package", packageName, null)
                    intent.data = uri
                    startActivity(intent)
                }

            }
            .setNegativeButton("cancel") { _, _ ->
                showIndefiniteSnackBar(
                    "We don't guarantee that the application will be functional without access to Received SMS",
                    "Ok"
                )
            }
            .create()
            .show()
    }

    fun showComingSoon() {
        showIndefiniteSnackBar(
            "This feature is not yet Available, Coming Soon.",
            "OK"
        )
    }

}