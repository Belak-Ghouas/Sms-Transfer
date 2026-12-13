package com.sms.pipe.view.addApplet

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.sms.pipe.R
import com.sms.pipe.data.ApiInterface
import com.sms.pipe.data.EmailVerification
import com.sms.pipe.data.EmailVerificationCode
import com.sms.pipe.data.datasources.SecureDataStore
import com.sms.pipe.databinding.FragmentCreateMailBinding
import com.sms.pipe.domain.repositories.UserRepository
import com.sms.pipe.utils.KEY_TOKEN
import com.sms.pipe.view.base.BaseFragment
import com.sms.pipe.view.base.BaseFragmentViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.koin.core.module.Module
import retrofit2.Response
import java.io.IOException

class CreateMailFragment : BaseFragment<BaseFragmentViewModel, FragmentCreateMailBinding>() {
    override val moduleList: List<Module> = emptyList()
    private val createAppletViewModel: CreateAppletViewModel by activityViewModels()
    private val api: ApiInterface by inject()
    private val userRepository: UserRepository by inject()
    private val secureDataStore: SecureDataStore by inject()
    private var accountEmail: String? = null

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { storeApplet() }

    override fun getViewBinding() = FragmentCreateMailBinding.inflate(layoutInflater)
    override fun getViewModelClass() = BaseFragmentViewModel::class

    override fun initViews() {
        binding.sendCode.setOnClickListener {
            runVerification(codeSent = true) { token -> api.sendEmailVerification(token) }
        }
        binding.verifyCode.setOnClickListener {
            val code = binding.code.text.toString()
            if (!code.matches(Regex("\\d{6}"))) {
                binding.code.error = getString(R.string.email_forward_code)
                return@setOnClickListener
            }
            runVerification { token ->
                api.confirmEmailVerification(token, EmailVerificationCode(code))
            }
        }
        binding.validateBtn.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    requireContext(), Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                storeApplet()
            }
        }
        runVerification { token -> api.emailVerification(token) }
    }

    override fun initObservers() {
        createAppletViewModel.appletStored.observe(viewLifecycleOwner) {
            if (it) {
                findNavController().navigate(R.id.action_CreateMailFragment_to_mainActivity)
                requireActivity().finish()
            } else {
                binding.validateBtn.isEnabled = true
                binding.status.setText(R.string.email_forward_verify_failed)
            }
        }
    }

    private fun runVerification(
        codeSent: Boolean = false,
        request: suspend (String) -> Response<EmailVerification>
    ) {
        binding.sendCode.isEnabled = false
        binding.verifyCode.isEnabled = false
        binding.validateBtn.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val user = userRepository.getUser()
                    val token = secureDataStore.getString(KEY_TOKEN)
                    if (user == null || !user.logged || token.isEmpty()) null
                    else user.email to request("Bearer $token")
                }
                if (result == null) {
                    binding.status.setText(R.string.email_forward_account_missing)
                } else {
                    accountEmail = result.first
                    binding.destination.text =
                        getString(R.string.email_forward_destination, result.first)
                    val verification = result.second.body()
                    if (!result.second.isSuccessful || verification == null) {
                        binding.status.setText(R.string.email_forward_verify_failed)
                    } else if (verification.verified) {
                        binding.status.setText(R.string.email_forward_verified)
                        binding.validateBtn.isEnabled = true
                    } else {
                        binding.status.setText(
                            if (codeSent) R.string.email_forward_code_sent
                            else R.string.email_forward_verify_description
                        )
                    }
                }
            } catch (exception: IOException) {
                binding.status.setText(R.string.email_forward_verify_failed)
            } finally {
                binding.sendCode.isEnabled = true
                binding.verifyCode.isEnabled = true
            }
        }
    }

    private fun storeApplet() {
        val email = accountEmail
        val applet = createAppletViewModel.newApplet
        if (email == null || applet == null) {
            binding.status.setText(R.string.email_forward_verify_failed)
            return
        }
        applet.channelName = email
        applet.userId = email
        binding.validateBtn.isEnabled = false
        createAppletViewModel.storeApplet()
    }
}
