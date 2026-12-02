package com.sms.pipe.view.login

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter

/**
 * Pages are described by factories rather than fragment instances: after the activity is
 * recreated (theme switch, font size change...) the fragment manager restores its own
 * instances, and handing it different ones for the same page crashes.
 */
class ViewPagerFragmentAdapter(activity: FragmentActivity) : FragmentStateAdapter(activity) {

    private val factories: ArrayList<() -> Fragment> = ArrayList()

    override fun getItemCount(): Int {
        return factories.size
    }

    fun addFragment(factory: () -> Fragment) {
        factories.add(factory)
        notifyItemInserted(factories.size - 1)
    }

    override fun createFragment(position: Int): Fragment {
        return factories[position]()
    }
}
