package com.sms.pipe.view.notifications

import android.content.Context
import com.sms.pipe.R
import com.sms.pipe.databinding.FragmentNotificationsBinding
import com.sms.pipe.di.vmNotificationModules
import com.sms.pipe.services.SendEmailWorker
import com.sms.pipe.view.base.BaseFragment
import org.koin.core.module.Module

class NotificationsFragment : BaseFragment<NotificationsViewModel, FragmentNotificationsBinding>() {

    override val moduleList: List<Module> = listOf(vmNotificationModules)

    override fun getViewBinding()= FragmentNotificationsBinding.inflate(layoutInflater)
    override fun getViewModelClass() = NotificationsViewModel::class

    override fun initViews() {
    }

    override fun initObservers() {
    }

    override fun onResume() {
        super.onResume()
        val alert = requireContext()
            .getSharedPreferences(SendEmailWorker.ALERT_PREFERENCES, Context.MODE_PRIVATE)
            .getString(SendEmailWorker.LAST_ALERT, null)
        binding.textNotifications.text = alert?.let {
            getString(R.string.email_forward_last_alert, it)
        } ?: getString(R.string.email_forward_no_alerts)
    }
}