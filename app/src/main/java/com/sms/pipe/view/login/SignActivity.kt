package com.sms.pipe.view.login

import android.os.Bundle
import android.content.Intent
import androidx.appcompat.app.AlertDialog
import android.util.Log
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.net.toUri
import androidx.viewpager2.widget.ViewPager2
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import com.sms.pipe.R
import com.sms.pipe.databinding.LoginActivityBinding
import com.sms.pipe.di.loginModule
import com.sms.pipe.domain.usecases.DidUserReadPrivacyPolicyUseCase
import com.sms.pipe.utils.ARG_IS_TERMS_NEED_ACCEPT
import com.sms.pipe.utils.ARG_LOGOUT_UNAUTHORIZED
import com.sms.pipe.view.base.BaseActivity
import com.sms.pipe.view.base.BaseBottomSheet.Companion.ARG_HEIGHT_WRAP_CONTENT
import com.sms.pipe.view.base.BaseBottomSheet.Companion.ARG_IS_CANCELLABLE
import com.sms.pipe.view.base.BaseBottomSheet.Companion.ARG_IS_DRAGGABLE
import com.sms.pipe.view.BannerAdController
import org.koin.android.ext.android.inject
import org.koin.core.module.Module


class SignActivity : BaseActivity<LoginActivityViewModel, LoginActivityBinding>() {
    override val moduleList: List<Module>
        get() = listOf(loginModule)


    override fun getViewModelClass() = LoginActivityViewModel::class
    override fun getViewBinding() = LoginActivityBinding.inflate(layoutInflater)

    private lateinit var pagerAdapter: ViewPagerFragmentAdapter
    private val didUserReadPolicy: DidUserReadPrivacyPolicyUseCase by inject()
    private val consentInformation by lazy { UserMessagingPlatform.getConsentInformation(this) }
    private var consentRequested = false
    private var consentUpdateComplete = false
    private var bannerVisible = false
    private var keyboardVisible = false
    private val bannerController by lazy {
        BannerAdController(
            this, binding.root, binding.adContainer,
            getString(R.string.admob_login_banner_ad_unit_id),
            { consentInformation.canRequestAds() },
            {
                bannerVisible = it
                updateAdViews()
            }
        )
    }

    private val listOfTitles by lazy {
        listOf(getString(R.string.action_login), getString(R.string.action_sign_up))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        didComeFromDeepLink()
        didComeFromLogout()
        supportFragmentManager.setFragmentResultListener(
            PrivacyPoliciesBottomSheet.TERMS_ACCEPTED_RESULT, this
        ) { _, _ -> requestAdConsent() }
        supportFragmentManager.setFragmentResultListener(
            RegistrationVerificationBottomSheet.VERIFIED_RESULT, this
        ) { _, _ ->
            binding.pager.currentItem = 0
            showIndefiniteSnackBar(
                getString(R.string.email_registration_verified), getString(R.string.action_close)
            )
        }
        if (didUserReadPolicy()) {
            requestAdConsent()
        } else if (supportFragmentManager.findFragmentByTag(POLICY_TAG) == null) {
            PrivacyPoliciesBottomSheet().apply {
                isCancelable = false
                arguments = Bundle().apply {
                    putBoolean(ARG_IS_TERMS_NEED_ACCEPT, true)
                    putBoolean(ARG_IS_CANCELLABLE, false)
                    putBoolean(ARG_IS_DRAGGABLE, false)
                    putBoolean(ARG_HEIGHT_WRAP_CONTENT, false)
                }
            }.show(supportFragmentManager, POLICY_TAG)
        }
    }

    private fun didComeFromDeepLink() {
        Log.d("LoginActivity ", "We Come from deepLink")
    }

    private fun didComeFromLogout() {
        intent.extras?.getBoolean(ARG_LOGOUT_UNAUTHORIZED, false)?.also {
            if (it) {
                showIndefiniteSnackBar("Session expired , need to login", "Ok")
            }
        }
    }

    override fun initViews() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.pager) { _, insets ->
            keyboardVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            updateAdViews()
            insets
        }
        binding.adPrivacyOptions.setOnClickListener { showAdPrivacyOptions() }
        pagerAdapter = ViewPagerFragmentAdapter(this)
        pagerAdapter.addFragment { LoginFragment() }
        pagerAdapter.addFragment { SignUpFragment() }

        // set Orientation in your ViewPager2
        binding.pager.orientation = ViewPager2.ORIENTATION_HORIZONTAL
        binding.pager.adapter = pagerAdapter
        TabLayoutMediator(binding.tabLayout, binding.pager) { tab: TabLayout.Tab, position: Int ->
            tab.text = listOfTitles[position]
        }.attach()
    }

    private fun requestAdConsent() {
        if (consentRequested || isFinishing || isDestroyed) return
        consentRequested = true
        consentInformation.requestConsentInfoUpdate(
            this,
            ConsentRequestParameters.Builder().build(),
            {
                if (isFinishing || isDestroyed) return@requestConsentInfoUpdate
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) { error ->
                    if (isFinishing || isDestroyed) return@loadAndShowConsentFormIfRequired
                    if (error != null) {
                        Log.w("AdMob", "Consent form failed (${error.errorCode}): ${error.message}")
                    }
                    completeAdConsent()
                }
            },
            { error ->
                if (!isFinishing && !isDestroyed) {
                    Log.w("AdMob", "Consent update failed (${error.errorCode}): ${error.message}")
                    completeAdConsent()
                }
            }
        )
    }

    private fun completeAdConsent() {
        consentUpdateComplete = true
        updateAdViews()
        bannerController.start()
    }

    private fun showAdPrivacyOptions() {
        if (isFinishing || isDestroyed || !binding.adPrivacyOptions.isEnabled) return
        bannerController.clear()
        binding.adPrivacyOptions.isEnabled = false
        UserMessagingPlatform.showPrivacyOptionsForm(this) { error ->
            if (isFinishing || isDestroyed) return@showPrivacyOptionsForm
            binding.adPrivacyOptions.isEnabled = true
            if (error != null) {
                Log.w("AdMob", "Privacy options failed (${error.errorCode}): ${error.message}")
                showIndefiniteSnackBar(getString(R.string.ad_privacy_error), getString(R.string.action_close))
            }
            updateAdViews()
            bannerController.start()
        }
    }

    private fun updateAdViews() {
        binding.adsSection.isVisible = bannerVisible && !keyboardVisible
        binding.adPrivacyOptions.isVisible = consentUpdateComplete && !keyboardVisible &&
            consentInformation.privacyOptionsRequirementStatus ==
                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }

    fun showTermsAndConditionsView() {
        PrivacyPoliciesBottomSheet().apply {
            isCancelable = false
            arguments = Bundle().apply { putBoolean(ARG_IS_TERMS_NEED_ACCEPT, false) }
            show(supportFragmentManager, "Terms&Conditions")
        }
    }


    override fun initObservers() {
        activityViewModel.loading.observe(this) {
            showOverlayProgress(it)
        }

        activityViewModel.pendingRegistration.observe(this) { registration ->
            if (registration != null) {
                if (supportFragmentManager.findFragmentByTag(
                        RegistrationVerificationBottomSheet.TAG
                    ) == null
                ) {
                    RegistrationVerificationBottomSheet.newInstance(registration).show(
                        supportFragmentManager, RegistrationVerificationBottomSheet.TAG
                    )
                }
                activityViewModel.consumePendingRegistration()
            }
        }
    }

    fun showAccountRecovery() {
        AlertDialog.Builder(this)
            .setTitle(R.string.email_registration_recovery_title)
            .setMessage(R.string.email_registration_recovery_message)
            .setPositiveButton(R.string.email_registration_verify_open) { _, _ ->
                startActivity(Intent(
                    Intent.ACTION_VIEW, "https://sms-pipe-web.web.app/register".toUri()
                ))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }


    private fun showOverlayProgress(isActivate: Boolean) {
        if (isActivate) {
            binding.loader.isIndeterminate = true
            binding.loader.visibility = View.VISIBLE
            binding.overlay.visibility = View.VISIBLE
        } else {
            binding.loader.visibility = View.INVISIBLE
            binding.overlay.visibility = View.GONE
        }

    }

    private companion object {
        const val POLICY_TAG = "login_policy"
    }
}