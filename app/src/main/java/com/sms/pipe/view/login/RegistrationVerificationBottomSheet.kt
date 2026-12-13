package com.sms.pipe.view.login

import android.os.Bundle
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.sms.pipe.R
import com.sms.pipe.data.ApiInterface
import com.sms.pipe.data.EmailVerificationCode
import com.sms.pipe.databinding.FragmentCreateMailBinding
import com.sms.pipe.view.EMAIL_VERIFICATION_RESEND_DELAY_MS
import com.sms.pipe.view.base.BaseBottomSheet
import com.sms.pipe.view.startEmailVerificationResend
import com.sms.pipe.view.updateEmailVerificationResend
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import java.io.IOException

class RegistrationVerificationBottomSheet : BaseBottomSheet() {
    private lateinit var binding: FragmentCreateMailBinding
    private val api: ApiInterface by inject()
    private var resendAvailableAt = 0L
    private var initialRequestStarted = false
    private var requestInProgress = false
    private var status = R.string.email_registration_code_description
    private var resendCountdown: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        resendAvailableAt = savedInstanceState?.getLong(RESEND_AVAILABLE_AT) ?: 0L
        initialRequestStarted = savedInstanceState?.getBoolean(INITIAL_REQUEST_STARTED) ?: false
        status = savedInstanceState?.getInt(STATUS) ?: status
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong(RESEND_AVAILABLE_AT, resendAvailableAt)
        outState.putBoolean(INITIAL_REQUEST_STARTED, initialRequestStarted)
        outState.putInt(STATUS, status)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        binding = FragmentCreateMailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun initViews() {
        binding.screenTitle.setText(R.string.email_registration_verify_title)
        binding.destination.text = getString(
            R.string.email_registration_destination, requireArguments().getString(EMAIL)
        )
        binding.verificationDescription.setText(R.string.email_registration_code_description)
        binding.verificationSection.isVisible = true
        binding.validateBtn.isVisible = false
        binding.status.setText(status)
        binding.sendCode.setOnClickListener { verify(sendCode = true) }
        binding.verifyCode.setOnClickListener {
            val code = binding.code.text.toString()
            if (!code.matches(Regex("\\d{6}"))) {
                binding.code.error = getString(R.string.email_forward_code)
            } else {
                verify(code = code)
            }
        }
        startCountdown()
        if (!initialRequestStarted) {
            initialRequestStarted = true
            verify(sendCode = true)
        }
    }

    private fun verify(sendCode: Boolean = false, code: String = "") {
        val token = requireArguments().getString(TOKEN)
        if (token.isNullOrBlank()) {
            setStatus(R.string.email_registration_session_expired)
            return
        }
        requestInProgress = true
        updateSendCodeButton()
        binding.verifyCode.isEnabled = false
        val requestView = binding.root
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = if (sendCode) {
                    api.sendRegistrationVerification("Bearer $token")
                } else {
                    api.confirmRegistrationVerification("Bearer $token", EmailVerificationCode(code))
                }
                val verification = response.body()
                if (!response.isSuccessful || verification == null) {
                    setStatus(
                        if (response.code() == 401) R.string.email_registration_session_expired
                        else R.string.email_forward_verify_failed
                    )
                } else if (verification.verified) {
                    parentFragmentManager.setFragmentResult(VERIFIED_RESULT, Bundle())
                    dismiss()
                } else if (sendCode) {
                    resendAvailableAt = SystemClock.elapsedRealtime() +
                        EMAIL_VERIFICATION_RESEND_DELAY_MS
                    setStatus(R.string.email_forward_code_sent)
                    startCountdown()
                } else {
                    setStatus(R.string.email_forward_verify_failed)
                }
            } catch (exception: IOException) {
                setStatus(R.string.email_forward_verify_failed)
            } finally {
                requestInProgress = false
                if (view === requestView) {
                    updateSendCodeButton()
                    binding.verifyCode.isEnabled = true
                }
            }
        }
    }

    private fun setStatus(message: Int) {
        status = message
        binding.status.setText(message)
    }

    private fun startCountdown() {
        resendCountdown?.cancel()
        resendCountdown = viewLifecycleOwner.startEmailVerificationResend(
            resendAvailableAt, ::updateSendCodeButton
        )
    }

    private fun updateSendCodeButton() {
        binding.sendCode.updateEmailVerificationResend(resendAvailableAt, requestInProgress)
    }

    companion object {
        const val VERIFIED_RESULT = "registration_email_verified"
        const val TAG = "registration_verification"
        private const val EMAIL = "email"
        private const val TOKEN = "verification_token"
        private const val RESEND_AVAILABLE_AT = "resend_available_at"
        private const val INITIAL_REQUEST_STARTED = "initial_request_started"
        private const val STATUS = "verification_status"

        fun newInstance(registration: PendingRegistration) =
            RegistrationVerificationBottomSheet().apply {
                arguments = bundleOf(
                    EMAIL to registration.email,
                    TOKEN to registration.verificationToken
                )
            }
    }
}
