package com.sms.pipe.view.home

import android.annotation.SuppressLint
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.tabs.TabLayoutMediator
import com.sms.pipe.R
import com.sms.pipe.databinding.ItemAppletBinding
import com.sms.pipe.databinding.ViewPagerHeaderBinding
import com.sms.pipe.utils.classTag
import com.sms.pipe.view.model.AppletFilterContent
import com.sms.pipe.view.model.AppletFilterSender
import com.sms.pipe.view.model.AppletType
import com.sms.pipe.view.model.AppletUi

class HomeAdapter(
    private val onClick: ((service: AppletUi) -> Unit)? = null,
    private val headerData: List<AppletType>,
    private val onHeaderClick: Visitor? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val TYPE_HEADER: Int = 0
        private const val TYPE_ITEM: Int = 1
    }

    private val data = mutableListOf<AppletUi>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == TYPE_ITEM) {
            val binding = ItemAppletBinding
                .inflate(LayoutInflater.from(parent.context), parent, false)
            AppletHolder(binding, onClick)
        } else {
            val binding = ViewPagerHeaderBinding
                .inflate(LayoutInflater.from(parent.context), parent, false)
            HeaderViewHolder(binding, onHeaderClick)
        }


    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (getItemViewType(position) == TYPE_ITEM) {
            (holder as AppletHolder).bind(data[position - 1])
        } else {
            (holder as HeaderViewHolder).bind(headerData)
        }
    }


    override fun getItemViewType(position: Int): Int {
        return if (position == 0) TYPE_HEADER
        else TYPE_ITEM
    }

    override fun getItemCount(): Int = data.size + 1


    @SuppressLint("NotifyDataSetChanged")
    fun setData(data: List<AppletUi>) {
        this.data.apply {
            clear()
            addAll(data)
            notifyDataSetChanged()
        }
    }

    class AppletHolder(
        val binding: ItemAppletBinding,
        private val listener: ((service: AppletUi) -> Unit)?
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(applet: AppletUi) {
            val context = binding.root.context
            binding.card.setOnClickListener {
                listener?.invoke(applet)
            }
            binding.card.visibility = View.VISIBLE
            binding.cardTitle.text = applet.appletName
            binding.cardSubtitle.setText(
                when (applet.type) {
                    AppletType.SLACK -> R.string.applet_to_slack
                    AppletType.MAIL -> R.string.applet_to_mail
                    else -> R.string.applet_to_device
                }
            )

            val sender = applet.filters.filterIsInstance<AppletFilterSender>().firstOrNull()?.value
            val content = applet.filters.filterIsInstance<AppletFilterContent>().firstOrNull()?.value
            binding.chipSender.apply {
                visibility = if (sender != null) View.VISIBLE else View.GONE
                text = sender
                contentDescription = sender?.let {
                    context.getString(R.string.applet_filter_sender_desc, it)
                }
            }
            binding.chipContent.apply {
                visibility = if (content != null) View.VISIBLE else View.GONE
                text = content?.let { context.getString(R.string.applet_content_value, it) }
                contentDescription = content?.let {
                    context.getString(R.string.applet_filter_content_desc, it)
                }
            }
            binding.filtersOr.visibility =
                if (sender != null && content != null) View.VISIBLE else View.GONE
            val hasFilter = sender != null || content != null
            binding.labelWhen.visibility = if (hasFilter) View.VISIBLE else View.GONE
            binding.filters.visibility = if (hasFilter) View.VISIBLE else View.GONE

            binding.chipDestination.text =
                if (applet.type == AppletType.SLACK && !applet.channelName.startsWith("#")) {
                    context.getString(R.string.applet_slack_channel, applet.channelName)
                } else {
                    applet.channelName
                }

            binding.typeIcon.setImageResource(
                when (applet.type) {
                    AppletType.SLACK -> R.drawable.ic_slack_64
                    AppletType.MAIL -> R.drawable.ic_mail_64
                    else -> R.drawable.ic_mobile_64
                }
            )
        }
    }


    class HeaderViewHolder(
        private val binding: ViewPagerHeaderBinding,
        private val visitor: Visitor?
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(headerData: List<AppletType>) {

            val childMembersAdapter = AppletTypeViewPagerAdapter(visitor)
            childMembersAdapter.setData(headerData)
            binding.viewPager.adapter = childMembersAdapter
            TabLayoutMediator(binding.indicator, binding.viewPager) { _, _ ->
            }.attach()
            binding.viewPager.orientation = ViewPager2.ORIENTATION_HORIZONTAL
            binding.viewPager.autoScroll(5000)
        }
    }
}