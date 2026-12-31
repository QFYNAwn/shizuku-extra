package moe.shizuku.manager.management

import android.view.LayoutInflater
import android.view.ViewGroup
import moe.shizuku.manager.R
import moe.shizuku.manager.databinding.AppListHeaderBinding
import rikka.recyclerview.BaseViewHolder
import rikka.recyclerview.BaseViewHolder.Creator

class AppListHeaderViewHolder(
    private val binding: AppListHeaderBinding
) : BaseViewHolder<AppListHeader>(binding.root) {

    companion object {
        @JvmField
        val CREATOR = Creator<AppListHeader> { inflater: LayoutInflater, parent: ViewGroup? ->
            AppListHeaderViewHolder(AppListHeaderBinding.inflate(inflater, parent, false))
        }
    }

    private var updating = false

    init {
        binding.filterGroup.setOnCheckedChangeListener { _, checkedId ->
            if (updating) return@setOnCheckedChangeListener
            val filter = when (checkedId) {
                R.id.filter_all -> AppFilter.ALL
                R.id.filter_authorized -> AppFilter.AUTHORIZED
                R.id.filter_unauthorized -> AppFilter.UNAUTHORIZED
                else -> return@setOnCheckedChangeListener
            }
            data.onFilterChanged.invoke(filter)
        }
    }

    override fun onBind() {
        updating = true
        binding.filterGroup.check(
            when (data.filter) {
                AppFilter.ALL -> R.id.filter_all
                AppFilter.AUTHORIZED -> R.id.filter_authorized
                AppFilter.UNAUTHORIZED -> R.id.filter_unauthorized
            }
        )
        updating = false
    }
}
