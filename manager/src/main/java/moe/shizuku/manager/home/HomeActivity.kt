package moe.shizuku.manager.home

import android.animation.ValueAnimator
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.text.method.LinkMovementMethod
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.view.animation.PathInterpolator
import android.graphics.drawable.Drawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.color.MaterialColors
import moe.shizuku.manager.R
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.adb.LocalNetworkPermission
import moe.shizuku.manager.app.ThemeBackground
import moe.shizuku.manager.app.AppBarActivity
import moe.shizuku.manager.app.ThemeHelper
import moe.shizuku.manager.databinding.AboutDialogBinding
import moe.shizuku.manager.databinding.HomeActivityBinding
import moe.shizuku.manager.ktx.toHtml
import moe.shizuku.manager.management.appsViewModel
import moe.shizuku.manager.settings.SettingsActivity
import moe.shizuku.manager.terminal.TerminalFragment
import moe.shizuku.manager.utils.AppIconCache
import moe.shizuku.manager.watchdog.WatchdogCore
import moe.shizuku.manager.watchdog.WatchdogService
import rikka.core.ktx.unsafeLazy
import rikka.lifecycle.Status
import rikka.lifecycle.viewModels
import rikka.recyclerview.addEdgeSpacing
import rikka.recyclerview.addItemSpacing
import rikka.recyclerview.fixEdgeEffect
import rikka.shizuku.Shizuku

abstract class HomeActivity : AppBarActivity() {

    enum class LocalNetworkAction {
        START_WIRELESS,
        PAIR_WIRELESS
    }

    private companion object {
        const val TAB_HOME = 0
        const val TAB_TERMINAL = 1
        const val KEY_CURRENT_TAB = "current_tab"
        const val KEY_PENDING_LOCAL_NETWORK_ACTION = "pending_local_network_action"
        const val TAG_TERMINAL = "terminal"
        const val TAB_ANIMATION_DURATION_MS = 280L
        const val INTERACTION_PAUSE_MS = 450L
    }

    private lateinit var binding: HomeActivityBinding
    private var appBarLayout: AppBarLayout? = null
    private var originalAppBarBackground: Drawable? = null
    private var originalAppBarElevation = 0f

    private var pendingLocalNetworkAction: LocalNetworkAction? = null
    private val localNetworkPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingLocalNetworkAction
        pendingLocalNetworkAction = null
        if (granted) {
            action?.let { performLocalNetworkAction(it) }
        } else if (!isFinishing && !isDestroyed) {
            showLocalNetworkPermissionDeniedDialog()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        checkServerStatus()
        appsModel.load(onlyCount = true)
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        checkServerStatus()
    }

    private val homeModel by viewModels { HomeViewModel() }
    private val appsModel by appsViewModel()
    private val adapter by unsafeLazy { HomeAdapter(homeModel, appsModel) }

    private var liquidGlassApplied = false
    private var currentTab = TAB_HOME
    private var tabTransitionGeneration = 0
    private val tabInterpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (currentTab == TAB_TERMINAL) {
                selectTab(TAB_HOME)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        currentTab = savedInstanceState?.getInt(KEY_CURRENT_TAB, TAB_HOME) ?: TAB_HOME
        pendingLocalNetworkAction = savedInstanceState
            ?.getString(KEY_PENDING_LOCAL_NETWORK_ACTION)
            ?.let { runCatching { LocalNetworkAction.valueOf(it) }.getOrNull() }
        window?.let { WindowCompat.setDecorFitsSystemWindows(it, false) }

        binding = HomeActivityBinding.inflate(layoutInflater)
        setContentView(binding.root)
        appBarLayout = findViewById(R.id.toolbar_container)
        originalAppBarBackground = appBarLayout?.background
        originalAppBarElevation = appBarLayout?.elevation ?: 0f

        setupWindowInsets()
        setupTabs()
        onBackPressedDispatcher.addCallback(this, backCallback)

        liquidGlassApplied = ThemeHelper.isLiquidGlassEnabled(this)
        applyLiquidGlass(liquidGlassApplied)

        homeModel.serviceStatus.observe(this) {
            if (it.status == Status.SUCCESS) {
                val status = homeModel.serviceStatus.value?.data ?: return@observe
                adapter.updateData()
                ShizukuSettings.setLastLaunchMode(if (status.uid == 0 || status.autoAdbShell) ShizukuSettings.LaunchMethod.ROOT else ShizukuSettings.LaunchMethod.ADB)
            }
        }
        appsModel.grantedCount.observe(this) {
            if (it.status == Status.SUCCESS) {
                adapter.updateData()
            }
        }

        val recyclerView = binding.list
        recyclerView.adapter = adapter
        recyclerView.fixEdgeEffect()
        recyclerView.addItemSpacing(top = 4f, bottom = 4f, unit = TypedValue.COMPLEX_UNIT_DIP)
        recyclerView.addEdgeSpacing(top = 4f, bottom = 4f, left = 16f, right = 16f, unit = TypedValue.COMPLEX_UNIT_DIP)

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        selectTab(currentTab, initial = true)
    }

    override fun onStart() {
        super.onStart()
        if (ShizukuSettings.isWatchdogEnabled()) {
            WatchdogService.start(this)
        }
    }

    fun runWithLocalNetworkPermission(action: LocalNetworkAction) {
        val permission = LocalNetworkPermission.required()
        if (permission == null || checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            performLocalNetworkAction(action)
            return
        }
        pendingLocalNetworkAction = action
        localNetworkPermissionLauncher.launch(permission)
    }

    private fun performLocalNetworkAction(action: LocalNetworkAction) {
        when (action) {
            LocalNetworkAction.START_WIRELESS -> StartWirelessAdbViewHolder.startWirelessAdb(this)
            LocalNetworkAction.PAIR_WIRELESS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                StartWirelessAdbViewHolder.startPairing(this)
            }
        }
    }

    private fun showLocalNetworkPermissionDeniedDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.local_network_permission_denied_title)
            .setMessage(R.string.local_network_permission_denied_message)
            .setPositiveButton(R.string.local_network_permission_open_settings) { _, _ ->
                startActivity(Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)
                ))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onResume() {
        super.onResume()

        val enabled = ThemeHelper.isLiquidGlassEnabled(this)
        if (enabled != liquidGlassApplied) {
            liquidGlassApplied = enabled
            recreate()
            return
        }

        applyLiquidGlass(enabled)
        binding.liquidGlassBackdrop.start()
        binding.liquidGlassSheen.start()
        checkServerStatus()

        // Authorization can be changed from the app management screen or a permission dialog
        // while this activity is paused; reload the count when we come back to the foreground.
        if (Shizuku.pingBinder()) {
            appsModel.load(onlyCount = true)
        }
    }

    override fun onPause() {
        finishTabTransition()
        binding.liquidGlassSheen.stop()
        binding.liquidGlassBackdrop.stop()
        super.onPause()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (this::binding.isInitialized && liquidGlassApplied) {
            binding.liquidGlassBackdrop.pauseAnimationTemporarily(INTERACTION_PAUSE_MS)
        }
    }

    private fun checkServerStatus() {
        homeModel.reload()
    }

    override fun onDestroy() {
        binding.liquidGlassBackdrop.release()
        super.onDestroy()
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
    }

    private fun applyLiquidGlass(enabled: Boolean) {
        binding.liquidGlassBackdrop.setBlurEnabled(ThemeHelper.isLiquidGlassBlurEnabled(this))
        binding.liquidGlassBackdrop.setRefractionEnabled(ThemeHelper.isLiquidGlassRefractionEnabled(this))
        binding.liquidGlassBackdrop.setGlassEnabled(enabled)
        binding.liquidGlassSheen.setSheenEnabled(
            enabled && ThemeHelper.isLiquidGlassSheenEnabled(this)
        )
        applyLiquidGlassAppBar(enabled)
        if (enabled) {
            binding.bottomNavigation.setCardBackgroundColor(Color.TRANSPARENT)
        } else if (!ThemeBackground.hasBackground(this)) {
            binding.bottomNavigation.setCardBackgroundColor(
                MaterialColors.getColor(
                    this,
                    com.google.android.material.R.attr.colorSurface,
                    Color.LTGRAY
                )
            )
        }
    }

    private fun applyLiquidGlassAppBar(enabled: Boolean) {
        val appBar = appBarLayout ?: return
        if (ThemeBackground.hasBackground(this)) {
            appBar.background = ColorDrawable(Color.TRANSPARENT)
            appBar.elevation = 0f
            return
        }
        if (enabled) {
            val surface = MaterialColors.getColor(
                this,
                com.google.android.material.R.attr.colorSurface,
                Color.BLACK
            )
            val darkSurface = ColorUtils.calculateLuminance(surface) < 0.5
            val topAlpha = if (darkSurface) 0.50f else 0.60f
            val bottomAlpha = if (darkSurface) 0.0f else 0.08f
            appBar.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    ColorUtils.setAlphaComponent(surface, (topAlpha * 255f).toInt()),
                    ColorUtils.setAlphaComponent(surface, (bottomAlpha * 255f).toInt())
                )
            )
            appBar.elevation = 0f
        } else {
            appBar.background = originalAppBarBackground
            appBar.elevation = originalAppBarElevation
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_CURRENT_TAB, currentTab)
        outState.putString(KEY_PENDING_LOCAL_NETWORK_ACTION, pendingLocalNetworkAction?.name)
        super.onSaveInstanceState(outState)
    }

    private fun setupWindowInsets() {
        val root = binding.root
        val tabRoot = binding.tabRoot
        val bottomNavigation = binding.bottomNavigation
        val baseTop = tabRoot.paddingTop
        val bottomNavigationParams = bottomNavigation.layoutParams as? ViewGroup.MarginLayoutParams
        val baseBottomMargin = bottomNavigationParams?.bottomMargin ?: 0

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val imeBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            } else {
                0
            }
            val keyboardShown = imeBottom > bars.bottom

            bottomNavigation.visibility = if (keyboardShown) View.GONE else View.VISIBLE
            tabRoot.setPadding(
                tabRoot.paddingLeft,
                baseTop + bars.top,
                tabRoot.paddingRight,
                if (keyboardShown) imeBottom else 0
            )
            bottomNavigationParams?.let {
                it.bottomMargin = baseBottomMargin + if (keyboardShown) 0 else bars.bottom
                bottomNavigation.layoutParams = it
            }
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun setupTabs() {
        binding.tabHome.setOnClickListener {
            if (currentTab != TAB_HOME) {
                selectTab(TAB_HOME)
            }
        }
        binding.tabTerminal.setOnClickListener {
            if (currentTab != TAB_TERMINAL) {
                selectTab(TAB_TERMINAL)
            }
        }
        binding.tabContent.onSwipeLeft = {
            if (currentTab == TAB_HOME) {
                selectTab(TAB_TERMINAL)
                true
            } else {
                false
            }
        }
        binding.tabContent.onSwipeRight = {
            if (currentTab == TAB_TERMINAL) {
                selectTab(TAB_HOME)
                true
            } else {
                false
            }
        }
    }

    private fun selectTab(tab: Int, initial: Boolean = false) {
        val previousTab = currentTab
        if (!initial && tab == previousTab) {
            return
        }

        finishTabTransition()

        currentTab = tab
        val terminal = tab == TAB_TERMINAL

        if (terminal) {
            ensureTerminalFragment()
        }
        (supportFragmentManager.findFragmentByTag(TAG_TERMINAL) as? TerminalFragment)?.setActive(terminal)

        binding.tabHome.isSelected = !terminal
        binding.tabTerminal.isSelected = terminal
        binding.tabHomeIcon.isSelected = !terminal
        binding.tabHomeLabel.isSelected = !terminal
        binding.tabTerminalIcon.isSelected = terminal
        binding.tabTerminalLabel.isSelected = terminal
        backCallback.isEnabled = terminal
        supportActionBar?.title = getString(if (terminal) R.string.terminal_title else R.string.app_name)
        invalidateOptionsMenu()

        if (!initial && !terminal) {
            hideKeyboard()
        }

        val width = binding.tabContent.width
        if (initial || width <= 0 || !animationsEnabled()) {
            binding.list.animate().cancel()
            binding.terminalContainer.animate().cancel()
            binding.list.translationX = 0f
            binding.terminalContainer.translationX = 0f
            binding.list.visibility = if (terminal) View.GONE else View.VISIBLE
            binding.terminalContainer.visibility = if (terminal) View.VISIBLE else View.GONE
            return
        }

        val incoming = if (terminal) binding.terminalContainer else binding.list
        val outgoing = if (terminal) binding.list else binding.terminalContainer
        incoming.visibility = View.VISIBLE
        outgoing.visibility = View.VISIBLE
        incoming.translationX = if (terminal) width.toFloat() else -width.toFloat()
        outgoing.translationX = 0f

        val generation = tabTransitionGeneration
        outgoing.animate()
            .translationX(if (terminal) -width.toFloat() else width.toFloat())
            .setDuration(TAB_ANIMATION_DURATION_MS)
            .setInterpolator(tabInterpolator)
            .start()
        incoming.animate()
            .translationX(0f)
            .setDuration(TAB_ANIMATION_DURATION_MS)
            .setInterpolator(tabInterpolator)
            .withEndAction {
                if (generation == tabTransitionGeneration) {
                    outgoing.visibility = View.GONE
                    outgoing.translationX = 0f
                    incoming.translationX = 0f
                }
            }
            .start()
    }

    private fun finishTabTransition() {
        tabTransitionGeneration++
        binding.list.animate().cancel()
        binding.terminalContainer.animate().cancel()
        binding.list.translationX = 0f
        binding.terminalContainer.translationX = 0f
        val terminal = currentTab == TAB_TERMINAL
        binding.list.visibility = if (terminal) View.GONE else View.VISIBLE
        binding.terminalContainer.visibility = if (terminal) View.VISIBLE else View.GONE
    }

    private fun animationsEnabled(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()
    }

    private fun ensureTerminalFragment() {
        if (supportFragmentManager.findFragmentByTag(TAG_TERMINAL) == null) {
            supportFragmentManager.beginTransaction()
                .add(R.id.terminal_container, TerminalFragment(), TAG_TERMINAL)
                .commitNow()
        }
    }

    private fun hideKeyboard() {
        currentFocus?.clearFocus()
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(
            binding.root.windowToken,
            0
        )
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (currentTab != TAB_HOME) {
            return false
        }
        menuInflater.inflate(R.menu.main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_about -> {
                val binding = AboutDialogBinding.inflate(LayoutInflater.from(this), null, false)
                binding.sourceCode.movementMethod = LinkMovementMethod.getInstance()
                binding.sourceCode.text = getString(
                    R.string.about_view_source_code,
                    "<b><a href=\"https://github.com/QFYNAwn/shizuku-extra\">GitHub</a></b>"
                ).toHtml()
                binding.icon.setImageBitmap(
                    AppIconCache.getOrLoadBitmap(
                        this,
                        applicationInfo,
                        Process.myUid() / 100000,
                        resources.getDimensionPixelOffset(R.dimen.default_app_icon_size)
                    )
                )
                binding.versionName.text = packageManager.getPackageInfo(packageName, 0).versionName
                MaterialAlertDialogBuilder(this)
                    .setView(binding.root)
                    .show()
                true
            }
            R.id.action_stop -> {
                if (!Shizuku.pingBinder()) {
                    return true
                }
                MaterialAlertDialogBuilder(this)
                    .setMessage(R.string.dialog_stop_message)
                    .setPositiveButton(android.R.string.ok) { _: DialogInterface?, _: Int ->
                        WatchdogCore.onUserStopped()
                        try {
                            Shizuku.exit()
                        } catch (e: Throwable) {
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                true
            }
            R.id.action_settings -> {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

}
