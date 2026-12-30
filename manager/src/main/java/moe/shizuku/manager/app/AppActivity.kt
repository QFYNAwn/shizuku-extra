package moe.shizuku.manager.app

import android.content.res.Resources
import android.content.res.Resources.Theme
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.annotation.RequiresApi
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import moe.shizuku.manager.R
import rikka.core.res.isNight
import rikka.core.res.resolveColor
import rikka.material.app.MaterialActivity

abstract class AppActivity : MaterialActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (ThemeHelper.isCustomThemeEnabled(this)) {
            DynamicColors.applyToActivityIfAvailable(
                this,
                DynamicColorsOptions.Builder()
                    .setContentBasedSource(ThemeHelper.getCustomThemeColor(this))
                    .build()
            )

            // Keep the pure black surfaces of the black night theme above the custom scheme.
            theme.applyStyle(ThemeHelper.getThemeStyleRes(this), true)
            window?.decorView?.context?.theme?.let { decorTheme ->
                decorTheme.applyStyle(
                    com.google.android.material.R.style.ThemeOverlay_Material3_PersonalizedColors,
                    true
                )
                decorTheme.applyStyle(ThemeHelper.getThemeStyleRes(this), true)
            }
        }
    }

    override fun computeUserThemeKey(): String {
        var key = ThemeHelper.getTheme(this) + ThemeHelper.isUsingSystemColor()
        if (ThemeHelper.isCustomThemeEnabled(this)) {
            key += "custom:" + ThemeHelper.getCustomThemeColor(this)
        }
        key += "background:" + ThemeBackground.signature(this)
        return key
    }

    override fun onResume() {
        super.onResume()
        ThemeBackground.onActivityResumed(this)
    }

    override fun onPause() {
        ThemeBackground.onActivityPaused(this)
        super.onPause()
    }

    override fun onApplyUserThemeResource(theme: Theme, isDecorView: Boolean) {
        if (ThemeHelper.isUsingSystemColor()) {
            if (resources.configuration.isNight())
                theme.applyStyle(R.style.ThemeOverlay_DynamicColors_Dark, true)
            else
                theme.applyStyle(R.style.ThemeOverlay_DynamicColors_Light, true)
        }

        theme.applyStyle(ThemeHelper.getThemeStyleRes(this), true)
    }

    @RequiresApi(Build.VERSION_CODES.M)
    override fun onApplyTranslucentSystemBars() {
        super.onApplyTranslucentSystemBars()

        val window = window
        val theme = theme

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            window?.decorView?.post {
                if (window.decorView.rootWindowInsets?.systemWindowInsetBottom ?: 0 >= Resources.getSystem().displayMetrics.density * 40) {
                    window.navigationBarColor =
                        theme.resolveColor(android.R.attr.navigationBarColor) and 0x00ffffff or -0x20000000
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        window.isNavigationBarContrastEnforced = false
                    }
                } else {
                    window.navigationBarColor = Color.TRANSPARENT
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        window.isNavigationBarContrastEnforced = true
                    }
                }
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        if (!super.onSupportNavigateUp()) {
            finish()
        }
        return true
    }
}
