package moe.shizuku.manager.management

import android.content.pm.PackageInfo
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import moe.shizuku.manager.Helps
import moe.shizuku.manager.R
import moe.shizuku.manager.authorization.AuthorizationManager
import moe.shizuku.manager.databinding.AppListItemBinding
import moe.shizuku.manager.ktx.toHtml
import moe.shizuku.manager.utils.AppIconCache
import moe.shizuku.manager.utils.ShizukuSystemApis
import moe.shizuku.manager.utils.UserHandleCompat
import rikka.html.text.HtmlCompat
import rikka.recyclerview.BaseViewHolder
import rikka.recyclerview.BaseViewHolder.Creator
import rikka.shizuku.Shizuku

class AppViewHolder(private val binding: AppListItemBinding) : BaseViewHolder<PackageInfo>(binding.root), View.OnClickListener {

    companion object {
        @JvmField
        val CREATOR = Creator<PackageInfo> { inflater: LayoutInflater, parent: ViewGroup? -> AppViewHolder(AppListItemBinding.inflate(inflater, parent, false)) }
    }


    private val icon get() = binding.icon
    private val name get() = binding.title
    private val pkg get() = binding.summary
    private val root get() = binding.requiresRoot
    private val authorizeAdb get() = binding.authorizeAdb
    private val authorizeRoot get() = binding.authorizeRoot

    init {
        itemView.filterTouchesWhenObscured = true
        itemView.setOnClickListener(this)
        authorizeAdb.setOnClickListener { onAuthorizationButtonClick(true) }
        authorizeRoot.setOnClickListener { onAuthorizationButtonClick(false) }
    }

    private inline val packageName get() = data.packageName
    private inline val ai get() = data.applicationInfo!!
    private inline val uid get() = ai.uid

    private var loadIconJob: Job? = null

    override fun onClick(v: View) {
        toggleAuthorization()
    }

    private fun onAuthorizationButtonClick(adbMode: Boolean) {
        val currentIsAdb = try {
            Shizuku.getUid() != 0
        } catch (_: Throwable) {
            return
        }
        if (currentIsAdb != adbMode) {
            val context = itemView.context
            val currentMode = context.getString(
                if (currentIsAdb) R.string.app_management_mode_adb
                else R.string.app_management_mode_root
            )
            Toast.makeText(
                context,
                context.getString(R.string.app_management_wrong_mode, currentMode),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        toggleAuthorization()
    }

    private fun toggleAuthorization() {
        val context = itemView.context
        try {
            if (AuthorizationManager.granted(packageName, uid)) {
                AuthorizationManager.revoke(packageName, uid)
            } else {
                AuthorizationManager.grant(packageName, uid)
            }
        } catch (e: SecurityException) {
            val uid = try {
                Shizuku.getUid()
            } catch (ex: Throwable) {
                return
            }
            if (uid != 0) {
                val dialog = MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.app_management_dialog_adb_is_limited_title)
                        .setMessage(context.getString(R.string.app_management_dialog_adb_is_limited_message, Helps.ADB.get()).toHtml(HtmlCompat.FROM_HTML_OPTION_TRIM_WHITESPACE))
                        .setPositiveButton(android.R.string.ok, null)
                        .create()
                dialog.setOnShowListener {
                    (it as AlertDialog).findViewById<TextView>(android.R.id.message)?.movementMethod = LinkMovementMethod.getInstance()
                }
                try {
                    dialog.show()
                } catch (ignored: Throwable) {
                }
            }
        }
        adapter.notifyItemChanged(adapterPosition, Any())
    }

    private fun updateAuthorizationViews() {
        val context = itemView.context
        val currentIsAdb = try {
            Shizuku.getUid() != 0
        } catch (_: Throwable) {
            true
        }
        val authorized = AuthorizationManager.granted(packageName, uid)

        if (currentIsAdb) {
            authorizeAdb.text = context.getString(
                if (authorized) R.string.app_management_authorized_adb
                else R.string.app_management_authorize_adb
            )
            authorizeRoot.text = context.getString(R.string.app_management_authorize_root)
        } else {
            authorizeAdb.text = context.getString(R.string.app_management_authorize_adb)
            authorizeRoot.text = context.getString(
                if (authorized) R.string.app_management_authorized_root
                else R.string.app_management_authorize_root
            )
        }
        authorizeAdb.alpha = if (currentIsAdb) 1f else 0.45f
        authorizeRoot.alpha = if (currentIsAdb) 0.45f else 1f
    }

    override fun onBind() {
        val pm = itemView.context.packageManager
        val userId = UserHandleCompat.getUserId(uid)
        icon.setImageDrawable(ai.loadIcon(pm))
        name.text = if (userId != UserHandleCompat.myUserId()) {
            val userInfo = ShizukuSystemApis.getUserInfo(userId)
            "${ai.loadLabel(pm)} - ${userInfo.name} ($userId)"
        } else {
            ai.loadLabel(pm)
        }
        pkg.text = ai.packageName
        root.visibility = if (ai.metaData != null && ai.metaData.getBoolean("moe.shizuku.client.V3_REQUIRES_ROOT")) View.VISIBLE else View.GONE
        binding.noShizukuApi.visibility =
            if (AuthorizationManager.isShizukuClient(data)) View.GONE else View.VISIBLE
        updateAuthorizationViews()

        loadIconJob = AppIconCache.loadIconBitmapAsync(context, ai, ai.uid / 100000, icon)
    }

    override fun onBind(payloads: List<Any>) {
        updateAuthorizationViews()
    }

    override fun onRecycle() {
        if (loadIconJob?.isActive == true) {
            loadIconJob?.cancel()
        }
    }
}
