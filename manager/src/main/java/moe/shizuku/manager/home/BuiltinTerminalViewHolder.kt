package moe.shizuku.manager.home

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import moe.shizuku.manager.R
import moe.shizuku.manager.databinding.HomeItemContainerBinding
import moe.shizuku.manager.databinding.HomeTerminalBinding
import moe.shizuku.manager.terminal.TerminalActivity
import rikka.recyclerview.BaseViewHolder
import rikka.recyclerview.BaseViewHolder.Creator

class BuiltinTerminalViewHolder(
    private val binding: HomeTerminalBinding,
    private val root: View
) : BaseViewHolder<Any?>(root) {

    companion object {
        val CREATOR = Creator<Any> { inflater: LayoutInflater, parent: ViewGroup? ->
            val outer = HomeItemContainerBinding.inflate(inflater, parent, false)
            val inner = HomeTerminalBinding.inflate(inflater, outer.root, true)
            BuiltinTerminalViewHolder(inner, outer.root)
        }
    }

    init {
        root.setOnClickListener { v ->
            v.context.startActivity(Intent(v.context, TerminalActivity::class.java))
        }
    }

    override fun onBind() {
        binding.text1.setText(R.string.terminal_title)
        binding.text2.setText(R.string.terminal_home_description)
    }
}
