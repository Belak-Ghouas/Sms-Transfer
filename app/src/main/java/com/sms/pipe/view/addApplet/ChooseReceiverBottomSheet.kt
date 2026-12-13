package com.sms.pipe.view.addApplet

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import com.sms.pipe.databinding.BottomSheetChooseReceiverBinding
import com.sms.pipe.view.MainActivity
import com.sms.pipe.view.base.BaseBottomSheet
import com.sms.pipe.view.model.AppletType


class ChooseReceiverBottomSheet : BaseBottomSheet() {

    private lateinit var binding: BottomSheetChooseReceiverBinding
    private val mActivity by lazy {
        requireActivity() as MainActivity
    }

    private val data: List<AppletType> by lazy {
        listOf(AppletType.MAIL, AppletType.DEVICE, AppletType.SLACK)
    }

    private val receiverAdapter: ChooseReceiverAdapter by lazy {
        ChooseReceiverAdapter(::onAppletTypeSelected)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = BottomSheetChooseReceiverBinding.inflate(requireActivity().layoutInflater)
        return binding.root
    }

    override fun initViews() {
        binding.recycler.apply {
            val linearLayoutManager = LinearLayoutManager(context)
            linearLayoutManager.orientation = LinearLayoutManager.HORIZONTAL
            layoutManager = linearLayoutManager
            setHasFixedSize(true)
            this.adapter = receiverAdapter
        }
        receiverAdapter.setData(data)
    }

    private fun onAppletTypeSelected(appletType: AppletType) {
        if (mActivity.openAppletCreation(appletType)) {
            dismissNow()
        }
    }

}