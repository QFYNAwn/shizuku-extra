package moe.shizuku.manager.management

import android.view.LayoutInflater
import android.view.ViewGroup
import moe.shizuku.manager.databinding.AppListLoadingBinding
import rikka.recyclerview.BaseViewHolder
import rikka.recyclerview.BaseViewHolder.Creator

class AppListLoadingViewHolder(
    private val binding: AppListLoadingBinding
) : BaseViewHolder<AppListLoading>(binding.root) {

    companion object {
        @JvmField
        val CREATOR = Creator<AppListLoading> { inflater: LayoutInflater, parent: ViewGroup? ->
            AppListLoadingViewHolder(AppListLoadingBinding.inflate(inflater, parent, false))
        }
    }
}
