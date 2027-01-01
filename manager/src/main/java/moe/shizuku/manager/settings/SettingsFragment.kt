package moe.shizuku.manager.settings

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.*
import androidx.recyclerview.widget.RecyclerView
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.shizuku.manager.R
import moe.shizuku.manager.ServiceMode
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.ShizukuSettings.KEEP_START_ON_BOOT
import moe.shizuku.manager.app.ThemeBackground
import moe.shizuku.manager.app.ThemeHelper
import moe.shizuku.manager.app.ThemeHelper.KEY_BLACK_NIGHT_THEME
import moe.shizuku.manager.app.ThemeHelper.KEY_CUSTOM_THEME
import moe.shizuku.manager.app.ThemeHelper.KEY_CUSTOM_THEME_COLOR
import moe.shizuku.manager.app.ThemeHelper.KEY_USE_SYSTEM_COLOR
import moe.shizuku.manager.ktx.isComponentEnabled
import moe.shizuku.manager.ktx.setComponentEnabled
import moe.shizuku.manager.ktx.toHtml
import moe.shizuku.manager.receiver.BootCompleteReceiver
import moe.shizuku.manager.starter.Starter
import moe.shizuku.manager.watchdog.WatchdogCore
import moe.shizuku.manager.watchdog.WatchdogService
import rikka.core.util.ResourceUtils
import rikka.material.app.LocaleDelegate
import rikka.recyclerview.addEdgeSpacing
import rikka.recyclerview.fixEdgeEffect
import rikka.shizuku.Shizuku
import rikka.shizuku.manager.ShizukuLocales
import rikka.widget.borderview.BorderRecyclerView
import java.util.*
import moe.shizuku.manager.ShizukuSettings.LANGUAGE as KEY_LANGUAGE
import moe.shizuku.manager.ShizukuSettings.NIGHT_MODE as KEY_NIGHT_MODE

class SettingsFragment : PreferenceFragmentCompat() {

    private lateinit var languagePreference: ListPreference
    private lateinit var nightModePreference: IntegerSimpleMenuPreference
    private lateinit var blackNightThemePreference: TwoStatePreference
    private lateinit var startOnBootPreference: TwoStatePreference
    private lateinit var rootStartAdbShellPreference: TwoStatePreference
    private lateinit var watchdogPreference: TwoStatePreference
    private lateinit var watchdogBackgroundPreference: Preference
    private lateinit var startupPreference: PreferenceCategory
    private lateinit var translationContributorsPreference: Preference
    private lateinit var useSystemColorPreference: TwoStatePreference
    private lateinit var customThemePreference: TwoStatePreference
    private lateinit var customThemeColorPreference: Preference
    private lateinit var backgroundImagePreference: Preference
    private lateinit var removeBackgroundImagePreference: Preference

    private val backgroundImagePicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                importThemeBackground(uri)
            }
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted && isAdded) {
                Toast.makeText(
                    requireContext(),
                    R.string.settings_watchdog_notification_denied,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = requireContext()

        preferenceManager.setStorageDeviceProtected()
        preferenceManager.sharedPreferencesName = ShizukuSettings.NAME
        preferenceManager.sharedPreferencesMode = Context.MODE_PRIVATE
        setPreferencesFromResource(R.xml.settings, null)

        languagePreference = findPreference(KEY_LANGUAGE)!!
        nightModePreference = findPreference(KEY_NIGHT_MODE)!!
        blackNightThemePreference = findPreference(KEY_BLACK_NIGHT_THEME)!!
        startOnBootPreference = findPreference(KEEP_START_ON_BOOT)!!
        rootStartAdbShellPreference = findPreference(ShizukuSettings.ROOT_START_ADB_SHELL)!!
        watchdogPreference = findPreference(ShizukuSettings.WATCHDOG_ENABLED)!!
        watchdogBackgroundPreference = findPreference("watchdog_background")!!
        startupPreference = findPreference("startup")!!
        translationContributorsPreference = findPreference("translation_contributors")!!
        useSystemColorPreference = findPreference(KEY_USE_SYSTEM_COLOR)!!
        customThemePreference = findPreference(KEY_CUSTOM_THEME)!!
        customThemeColorPreference = findPreference(KEY_CUSTOM_THEME_COLOR)!!
        backgroundImagePreference = findPreference("theme_background_image")!!
        removeBackgroundImagePreference = findPreference("theme_background_remove")!!

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            findPreference<Preference>(ThemeHelper.KEY_LIQUID_GLASS_BLUR)?.isVisible = false
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            findPreference<Preference>(ThemeHelper.KEY_LIQUID_GLASS_REFRACTION)?.isVisible = false
        }

        val componentName = ComponentName(context.packageName, BootCompleteReceiver::class.java.name)

        startOnBootPreference.isChecked = context.packageManager.isComponentEnabled(componentName)
        startOnBootPreference.onPreferenceChangeListener =
            Preference.OnPreferenceChangeListener { _: Preference?, newValue: Any ->
                if (newValue is Boolean) {
                    context.packageManager.setComponentEnabled(componentName, newValue)
                    context.packageManager.isComponentEnabled(componentName) == newValue
                } else false
            }

        rootStartAdbShellPreference.isChecked = ShizukuSettings.isRootStartAdbShellEnabled()
        rootStartAdbShellPreference.onPreferenceChangeListener =
            Preference.OnPreferenceChangeListener { _: Preference?, newValue: Any ->
                if (newValue is Boolean) {
                    ShizukuSettings.setRootStartAdbShellEnabled(newValue)
                    applyRootStartAdbShell(newValue)
                    true
                } else {
                    false
                }
            }

        watchdogPreference.isChecked = ShizukuSettings.isWatchdogEnabled()
        watchdogPreference.onPreferenceChangeListener =
            Preference.OnPreferenceChangeListener { _: Preference?, newValue: Any ->
                if (newValue is Boolean) {
                    ShizukuSettings.setWatchdogEnabled(newValue)
                    ShizukuSettings.setWatchdogUserStopped(false)
                    if (newValue) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            requireContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        WatchdogService.start(requireContext())
                        WatchdogCore.requestRecovery(requireContext())
                    } else {
                        WatchdogService.stop(requireContext())
                    }
                    updateWatchdogBackgroundPreference()
                    true
                } else {
                    false
                }
            }

        watchdogBackgroundPreference.setOnPreferenceClickListener {
            openWatchdogBackgroundSettings()
            true
        }
        updateWatchdogBackgroundPreference()

        languagePreference.onPreferenceChangeListener =
            Preference.OnPreferenceChangeListener { _: Preference?, newValue: Any ->
                if (newValue is String) {
                    val locale: Locale = if ("SYSTEM" == newValue) {
                        LocaleDelegate.systemLocale
                    } else {
                        Locale.forLanguageTag(newValue)
                    }
                    LocaleDelegate.defaultLocale = locale
                    activity?.recreate()
                }
                true
            }

        setupLocalePreference()

        nightModePreference.value = ShizukuSettings.getNightMode()
        nightModePreference.onPreferenceChangeListener =
            Preference.OnPreferenceChangeListener { _: Preference?, value: Any? ->
                if (value is Int) {
                    if (ShizukuSettings.getNightMode() != value) {
                        AppCompatDelegate.setDefaultNightMode(value)
                        activity?.recreate()
                    }
                }
                true
            }
        if (ShizukuSettings.getNightMode() != AppCompatDelegate.MODE_NIGHT_NO) {
            blackNightThemePreference.isChecked = ThemeHelper.isBlackNightTheme(context)
            blackNightThemePreference.onPreferenceChangeListener =
                Preference.OnPreferenceChangeListener { _: Preference?, _: Any? ->
                    if (ResourceUtils.isNightMode(context.resources.configuration)) {
                        activity?.recreate()
                    }
                    true
                }
        } else {
            blackNightThemePreference.isVisible = false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            useSystemColorPreference.onPreferenceChangeListener =
                Preference.OnPreferenceChangeListener { _: Preference?, value: Any? ->
                    if (value is Boolean) {
                        if (ThemeHelper.isUsingSystemColor() != value) {
                            activity?.recreate()
                        }
                    }
                    true
                }
        } else {
            useSystemColorPreference.isVisible = false
        }

        var customThemeEnabled = false
        if (ThemeHelper.isCustomThemeAvailable()) {
            customThemeEnabled = ThemeHelper.isCustomThemeEnabled()
            customThemePreference.isChecked = customThemeEnabled
            customThemePreference.onPreferenceChangeListener =
                Preference.OnPreferenceChangeListener { _: Preference?, value: Any? ->
                    if (value is Boolean) {
                        ThemeHelper.setCustomThemeEnabled(context, value)
                        activity?.recreate()
                        true
                    } else false
                }

            updateCustomThemeColorSummary(customThemeColorPreference, context)
            customThemeColorPreference.setOnPreferenceClickListener {
                ThemeColorDialogFragment.newInstance(ThemeHelper.getCustomThemeColor(context))
                    .show(childFragmentManager, "theme_color")
                true
            }
            childFragmentManager.setFragmentResultListener(
                ThemeColorDialogFragment.RESULT_KEY,
                this
            ) { _, result ->
                val color = result.getInt(ThemeColorDialogFragment.EXTRA_COLOR)
                childFragmentManager.clearFragmentResult(ThemeColorDialogFragment.RESULT_KEY)
                ThemeHelper.setCustomThemeColor(context, color)
                ThemeHelper.setCustomThemeEnabled(context, true)
                activity?.recreate()
            }
        } else {
            customThemePreference.isVisible = false
            customThemeColorPreference.isVisible = false
        }
        if (customThemeEnabled) {
            useSystemColorPreference.isVisible = false
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            useSystemColorPreference.isVisible = true
            useSystemColorPreference.isChecked = ThemeHelper.isUsingSystemColor()
        }

        updateThemeBackgroundPreferences(context)
        backgroundImagePreference.setOnPreferenceClickListener {
            backgroundImagePicker.launch("image/*")
            true
        }
        removeBackgroundImagePreference.setOnPreferenceClickListener {
            if (!ThemeBackground.delete(context)) {
                Toast.makeText(
                    context,
                    R.string.settings_theme_background_remove_failed,
                    Toast.LENGTH_SHORT
                ).show()
            }
            true
        }

        val contributors = context.getString(R.string.translation_contributors).toHtml().toString()
        if (contributors.isNotBlank()) {
            translationContributorsPreference.summary = contributors
        } else {
            translationContributorsPreference.isVisible = false
        }
    }

    private fun applyRootStartAdbShell(enabled: Boolean) {
        val uid = try {
            if (!Shizuku.pingBinder()) return
            Shizuku.getUid()
        } catch (_: Throwable) {
            return
        }
        val autoAdbShell = ServiceMode.isAutoAdbShell()
        val restart = if (enabled) uid == 0 else autoAdbShell
        if (!restart) {
            return
        }

        val appContext = requireContext().applicationContext
        Toast.makeText(
            appContext,
            R.string.settings_root_start_adb_shell_restarting,
            Toast.LENGTH_SHORT
        ).show()

        CoroutineScope(Dispatchers.IO).launch {
            WatchdogCore.beginManualStart()
            try {
                if (!Shell.getShell().isRoot) {
                    Shell.getCachedShell()?.close()
                }
                if (!Shell.getShell().isRoot) {
                    withContext(Dispatchers.Main) {
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                R.string.settings_root_start_adb_shell_restart_failed,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    return@launch
                }
                Shell.cmd(Starter.rootCommand).exec()
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    if (isAdded) {
                        Toast.makeText(
                            requireContext(),
                            R.string.settings_root_start_adb_shell_restart_failed,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } finally {
                WatchdogCore.endManualStart()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateWatchdogBackgroundPreference()
    }

    private fun updateWatchdogBackgroundPreference() {
        if (!::watchdogBackgroundPreference.isInitialized) return

        val enabled = ShizukuSettings.isWatchdogEnabled()
        watchdogBackgroundPreference.isVisible = enabled
        if (!enabled) return

        val context = requireContext()
        val ignoring = context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true
        watchdogBackgroundPreference.summary = context.getString(
            if (ignoring) {
                R.string.settings_watchdog_background_ignored
            } else {
                R.string.settings_watchdog_background_summary
            }
        )
    }

    private fun openWatchdogBackgroundSettings() {
        val context = requireContext()
        val packageUri = Uri.parse("package:${context.packageName}")
        val ignoring = context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true

        val primaryIntent = if (ignoring) {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
        } else {
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri)
        }

        try {
            startActivity(primaryIntent)
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
            } catch (_: Throwable) {
            }
        }
    }

    private fun updateCustomThemeColorSummary(preference: Preference, context: Context) {
        val color = ThemeHelper.getCustomThemeColor(context)
        preference.summary = context.getString(
            R.string.settings_custom_theme_color_summary,
            String.format(Locale.US, "#%06X", color and 0xFFFFFF)
        )
    }

    private fun updateThemeBackgroundPreferences(context: Context) {
        val hasBackground = ThemeBackground.hasBackground(context)
        backgroundImagePreference.summary = context.getString(
            if (hasBackground) {
                R.string.settings_theme_background_set
            } else {
                R.string.settings_theme_background_summary
            }
        )
        removeBackgroundImagePreference.isVisible = hasBackground
        removeBackgroundImagePreference.isEnabled = true
    }

    private fun importThemeBackground(uri: Uri) {
        if (!isAdded) return

        val context = requireContext()
        val applicationContext = context.applicationContext
        backgroundImagePreference.isEnabled = false
        removeBackgroundImagePreference.isEnabled = false
        backgroundImagePreference.summary = getString(R.string.settings_theme_background_importing)

        CoroutineScope(Dispatchers.IO).launch {
            val imported = ThemeBackground.importImage(applicationContext, uri)
            withContext(Dispatchers.Main) {
                if (!isAdded) return@withContext

                backgroundImagePreference.isEnabled = true
                removeBackgroundImagePreference.isEnabled = true
                if (!imported) {
                    updateThemeBackgroundPreferences(requireContext())
                    Toast.makeText(
                        requireContext(),
                        R.string.settings_theme_background_failed,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    override fun onCreateRecyclerView(
        inflater: LayoutInflater,
        parent: ViewGroup,
        savedInstanceState: Bundle?
    ): RecyclerView {
        val recyclerView = super.onCreateRecyclerView(inflater, parent, savedInstanceState) as BorderRecyclerView
        recyclerView.fixEdgeEffect()
        recyclerView.addEdgeSpacing(bottom = 8f, unit = TypedValue.COMPLEX_UNIT_DIP)

        val lp = recyclerView.layoutParams
        if (lp is FrameLayout.LayoutParams) {
            lp.rightMargin = recyclerView.context.resources.getDimension(R.dimen.rd_activity_horizontal_margin).toInt()
            lp.leftMargin = lp.rightMargin
        }

        return recyclerView
    }

    private fun setupLocalePreference() {
        val localeTags = ShizukuLocales.LOCALES
        val displayLocaleTags = ShizukuLocales.DISPLAY_LOCALES

        languagePreference.entries = displayLocaleTags
        languagePreference.entryValues = localeTags

        val currentLocaleTag = languagePreference.value
        val currentLocaleIndex = localeTags.indexOf(currentLocaleTag)
        val currentLocale = ShizukuSettings.getLocale()
        val localizedLocales = mutableListOf<CharSequence>()

        for ((index, displayLocale) in displayLocaleTags.withIndex()) {
            if (index == 0) {
                localizedLocales.add(getString(R.string.follow_system))
                continue
            }

            val locale = Locale.forLanguageTag(displayLocale.toString())
            val localeName = if (!TextUtils.isEmpty(locale.script))
                locale.getDisplayScript(locale)
            else
                locale.getDisplayName(locale)

            val localizedLocaleName = if (!TextUtils.isEmpty(locale.script))
                locale.getDisplayScript(currentLocale)
            else
                locale.getDisplayName(currentLocale)

            localizedLocales.add(
                if (index != currentLocaleIndex) {
                    "$localeName<br><small>$localizedLocaleName<small>".toHtml()
                } else {
                    localizedLocaleName
                }
            )
        }

        languagePreference.entries = localizedLocales.toTypedArray()

        languagePreference.summary = when {
            TextUtils.isEmpty(currentLocaleTag) || "SYSTEM" == currentLocaleTag -> {
                getString(R.string.follow_system)
            }
            currentLocaleIndex != -1 -> {
                val localizedLocale = localizedLocales[currentLocaleIndex]
                val newLineIndex = localizedLocale.indexOf('\n')
                if (newLineIndex == -1) {
                    localizedLocale.toString()
                } else {
                    localizedLocale.subSequence(0, newLineIndex).toString()
                }
            }
            else -> {
                ""
            }
        }
    }
}
