package com.sms.pipe.view.base

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.viewbinding.ViewBinding
import org.koin.androidx.viewmodel.ext.android.getViewModel
import org.koin.core.context.loadKoinModules
import org.koin.core.module.Module
import kotlin.reflect.KClass


abstract class BaseFragment<VM : BaseFragmentViewModel, B : ViewBinding> : Fragment() {

    protected lateinit var fragmentViewModel: VM
    lateinit var binding: B
    abstract val moduleList: List<Module>


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadKoinModules(moduleList)
        fragmentViewModel = getViewModel(clazz = getViewModelClass())
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = getViewBinding()
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        initViews()
        initObservers()
    }

    abstract fun getViewModelClass(): KClass<VM>
    abstract fun getViewBinding(): B
    abstract fun initViews()
    abstract fun initObservers()
}