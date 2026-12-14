package com.sms.pipe.view

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.isVisible
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.forEach
import androidx.navigation.findNavController
import androidx.navigation.ui.setupWithNavController
import com.google.android.play.core.review.ReviewManagerFactory
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.google.firebase.messaging.FirebaseMessaging
import com.sms.pipe.BuildConfig
import com.sms.pipe.R
import com.sms.pipe.databinding.ActivityMainBinding
import com.sms.pipe.di.mainActivityModule
import com.sms.pipe.services.AnnouncementMessagingService
import com.sms.pipe.utils.ARG_APPLET_TYPE
import com.sms.pipe.utils.ARG_IS_TERMS_NEED_ACCEPT
import com.sms.pipe.utils.PLAY_STORE_BASE_URL
import com.sms.pipe.view.base.BaseActivity
import com.sms.pipe.view.base.BaseBottomSheet.Companion.ARG_HEIGHT_WRAP_CONTENT
import com.sms.pipe.view.base.BaseBottomSheet.Companion.ARG_IS_CANCELLABLE
import com.sms.pipe.view.base.BaseBottomSheet.Companion.ARG_IS_DRAGGABLE
import com.sms.pipe.view.model.AppletType
import org.greenrobot.eventbus.EventBus
import org.koin.core.module.Module
import androidx.core.net.toUri
import androidx.core.content.edit


const val PERMISSION_REQUEST_CODE = 99
private const val KEY_PENDING_APPLET_TYPE = "pending_applet_type"

class MainActivity : BaseActivity<MainActivityViewModel, ActivityMainBinding>() {

    var needRefresh = false
    private var pendingAppletType: AppletType? = null
    private val announcementPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) enableAnnouncements()
        else showIndefiniteSnackBar(
            getString(R.string.app_announcements_permission_denied), getString(R.string.action_close)
        )
    }

    // The bottom navigation bar keeps itself above the system navigation bar.
    override val padsBottomInset = false
    private var isFirstTime = true
    private val adConsentInformation by lazy {
        UserMessagingPlatform.getConsentInformation(this)
    }
    private var adConsentFlowStarted = false
    private val bannerAdController by lazy {
        BannerAdController(
            this, binding.container, binding.adContainer,
            getString(R.string.admob_banner_ad_unit_id),
            { adConsentInformation.canRequestAds() },
            { updateAdPrivacyOptionsState() }
        )
    }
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
        pendingAppletType = savedInstanceState?.getString(KEY_PENDING_APPLET_TYPE)
            ?.let(AppletType::valueOf)
        super.onCreate(savedInstanceState)
        binding.navView.setupWithNavController(navController)
        activityViewModel.getApplet()
        activityViewModel.refresh()
        showPrivacyPolicy()
        navController.addOnDestinationChangedListener { _, destination, _ ->
            if (destination.id != R.id.privacyPolicy && activityViewModel.didUserReadPolicy()) {
                startAdConsentFlow()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        pendingAppletType?.let { outState.putString(KEY_PENDING_APPLET_TYPE, it.name) }
        super.onSaveInstanceState(outState)
    }

    private fun startAdConsentFlow() {
        if (adConsentFlowStarted || isFinishing || isDestroyed) return
        adConsentFlowStarted = true
        adConsentInformation.requestConsentInfoUpdate(
            this,
            ConsentRequestParameters.Builder().build(),
            {
                if (isFinishing || isDestroyed) return@requestConsentInfoUpdate
                updateAdPrivacyOptionsState()
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) { error ->
                    if (isFinishing || isDestroyed) return@loadAndShowConsentFormIfRequired
                    if (error != null) {
                        Log.w("AdMob", "Consent form failed (${error.errorCode}): ${error.message}")
                    }
                    onAdConsentFlowFinished()
                }
            },
            { error ->
                if (!isFinishing && !isDestroyed) {
                    Log.w("AdMob", "Consent update failed (${error.errorCode}): ${error.message}")
                    onAdConsentFlowFinished()
                }
            }
        )
    }

    private fun onAdConsentFlowFinished() {
        updateAdPrivacyOptionsState()
        bannerAdController.start()
        val preferences = getSharedPreferences("announcements", MODE_PRIVATE)
        if (!preferences.getBoolean("prompt_shown", false)) {
            requestAnnouncementPermission()
        } else {
            checkReviews()
        }
    }

    fun showAnnouncementOptions() {
        val previouslyRequested = getSharedPreferences("announcements", MODE_PRIVATE)
            .getBoolean("prompt_shown", false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED &&
            (!previouslyRequested || ActivityCompat.shouldShowRequestPermissionRationale(
                this, Manifest.permission.POST_NOTIFICATIONS
            ))
        ) {
            requestAnnouncementPermission()
        } else {
            getSharedPreferences("announcements", MODE_PRIVATE)
                .edit { putBoolean("prompt_shown", true) }
            enableAnnouncements()
            openAnnouncementSettings()
        }
    }

    private fun requestAnnouncementPermission() {
        getSharedPreferences("announcements", MODE_PRIVATE)
            .edit { putBoolean("prompt_shown", true) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            announcementPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            enableAnnouncements()
        }
    }

    private fun enableAnnouncements() {
        FirebaseMessaging.getInstance().isAutoInitEnabled = true
        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            if (BuildConfig.DEBUG) {
                Log.d("FCM_TEST", token)
            }
        }.addOnFailureListener { error ->
            Log.w("Announcements", "Could not register for announcements", error)
            if (!isFinishing && !isDestroyed) {
                showIndefiniteSnackBar(
                    getString(R.string.app_announcements_registration_failed),
                    getString(R.string.action_close)
                )
            }
        }
    }

    private fun openAnnouncementSettings() {
        val settings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !NotificationManagerCompat.from(this).areNotificationsEnabled()
        ) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, AnnouncementMessagingService.CHANNEL_ID)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        }
        startActivity(settings)
    }

    private fun updateAdPrivacyOptionsState() {
        _adPrivacyOptionsRequired.value =
            adConsentInformation.privacyOptionsRequirementStatus ==
                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        binding.adsSection.isVisible = binding.adContainer.isVisible
    }

    fun showAdPrivacyOptions() {
        if (_adPrivacyOptionsRequired.value != true || _adPrivacyOptionsEnabled.value != true ||
            isFinishing || isDestroyed) return
        // Stop refreshing the old banner while the user changes their choices.
        bannerAdController.clear()
        _adPrivacyOptionsEnabled.value = false
        UserMessagingPlatform.showPrivacyOptionsForm(this) { error ->
            if (isFinishing || isDestroyed) return@showPrivacyOptionsForm
            _adPrivacyOptionsEnabled.value = true
            if (error != null) {
                Log.w("AdMob", "Privacy options failed (${error.errorCode}): ${error.message}")
                showIndefiniteSnackBar(getString(R.string.ad_privacy_error), getString(R.string.action_close))
            }
            updateAdPrivacyOptionsState()
            bannerAdController.start()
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
        if (needRefresh) {
            needRefresh = false
            showIndefiniteSnackBar("Need to refresh after adding you app to slack ", "refresh")
        }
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
                val reviewInfo = task.result ?: return@addOnCompleteListener
                val flow = manager.launchReviewFlow(this, reviewInfo)
                flow.addOnFailureListener {
                    openPlayStore()
                }
                flow.addOnSuccessListener {
                    activityViewModel.onReviewSuccess()
                }
            } else {
                openPlayStore()
            }
        }
    }

    private fun openPlayStore() {
        startActivity(Intent(Intent.ACTION_VIEW, PLAY_STORE_BASE_URL.toUri()).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        })
    }

    private fun createNewApplet() {
        navController.navigate(R.id.action_navigation_main_to_bottomSheetChooser)
    }

    fun openAppletCreation(appletType: AppletType): Boolean {
        if (!isReceiveSMSGranted()) {
            pendingAppletType = appletType
            askReceiveSMSPermission(onDismissed = { pendingAppletType = null })
            return false
        }

        when (appletType) {
            AppletType.SLACK -> {
                if (activityViewModel.hasSlack.value != true) {
                    needRefresh = true
                    navController.navigate(R.id.action_navigation_main_to_bottomSheetAddToSlack)
                    return false
                }
            }
            AppletType.DEVICE, AppletType.MAIL -> Unit
            AppletType.UNKNOWN -> {
                Log.w("MainActivity", "Cannot create an applet with an unknown type")
                return false
            }
        }
        val args = Bundle().apply {
            putString(ARG_APPLET_TYPE, appletType.name)
        }
        navController.navigate(R.id.action_navigation_main_to_createAppletActivity, args)
        return true
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != PERMISSION_REQUEST_CODE) return
        val receiveSmsIndex = permissions.indexOf(Manifest.permission.RECEIVE_SMS)
        if (receiveSmsIndex == -1) return

        val appletType = pendingAppletType
        pendingAppletType = null
        if (appletType != null &&
            grantResults.getOrNull(receiveSmsIndex) == PackageManager.PERMISSION_GRANTED
        ) {
            if (navController.currentDestination?.id == R.id.bottomSheetChooser) {
                navController.popBackStack()
            }
            openAppletCreation(appletType)
        }
    }


    private fun askPermission() {
        val permissions = allPermissionsAreGranted()
        if (permissions.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, permissions.toTypedArray(), PERMISSION_REQUEST_CODE)
        }
    }

    override fun onPermissionDenied() {
        pendingAppletType = null
        showIndefiniteSnackBar(
            "We don't guarantee that the application will be functional without access to Received SMS",
            "Ok"
        )
        isFirstTime = false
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