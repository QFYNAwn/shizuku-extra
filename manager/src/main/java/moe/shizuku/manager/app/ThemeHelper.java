package moe.shizuku.manager.app;

import android.content.Context;
import android.os.Build;

import androidx.annotation.StyleRes;

import com.google.android.material.color.DynamicColors;

import moe.shizuku.manager.R;
import moe.shizuku.manager.ShizukuSettings;
import moe.shizuku.manager.utils.EnvironmentUtils;
import rikka.core.util.ResourceUtils;

public class ThemeHelper {

    private static final String THEME_DEFAULT = "DEFAULT";
    private static final String THEME_BLACK = "BLACK";

    public static final String KEY_LIGHT_THEME = "light_theme";
    public static final String KEY_BLACK_NIGHT_THEME = "black_night_theme";
    public static final String KEY_USE_SYSTEM_COLOR = "use_system_color";
    public static final String KEY_LIQUID_GLASS = "liquid_glass";
    public static final String KEY_LIQUID_GLASS_BLUR = "liquid_glass_blur";
    public static final String KEY_LIQUID_GLASS_REFRACTION = "liquid_glass_refraction";
    public static final String KEY_LIQUID_GLASS_SHEEN = "liquid_glass_sheen";
    public static final String KEY_CUSTOM_THEME = "custom_theme";
    public static final String KEY_CUSTOM_THEME_COLOR = "custom_theme_color";

    public static final int DEFAULT_CUSTOM_THEME_COLOR = 0xFF3F51B5;

    public static boolean isBlackNightTheme(Context context) {
        return ShizukuSettings.getPreferences().getBoolean(KEY_BLACK_NIGHT_THEME, EnvironmentUtils.isWatch(context));
    }

    public static boolean isUsingSystemColor() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && !isCustomThemeEnabled()
                && ShizukuSettings.getPreferences().getBoolean(KEY_USE_SYSTEM_COLOR, true);
    }

    public static boolean isCustomThemeAvailable() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && DynamicColors.isDynamicColorAvailable();
    }

    public static boolean isCustomThemeEnabled() {
        return isCustomThemeAvailable()
                && ShizukuSettings.getPreferences().getBoolean(KEY_CUSTOM_THEME, false);
    }

    public static boolean isCustomThemeEnabled(Context context) {
        return isCustomThemeEnabled();
    }

    public static int getCustomThemeColor(Context context) {
        return ShizukuSettings.getPreferences().getInt(KEY_CUSTOM_THEME_COLOR, DEFAULT_CUSTOM_THEME_COLOR);
    }

    public static void setCustomThemeColor(Context context, int color) {
        ShizukuSettings.getPreferences().edit().putInt(KEY_CUSTOM_THEME_COLOR, color).apply();
    }

    public static void setCustomThemeEnabled(Context context, boolean enabled) {
        ShizukuSettings.getPreferences().edit().putBoolean(KEY_CUSTOM_THEME, enabled).apply();
    }

    public static boolean isLiquidGlassEnabled(Context context) {
        return ShizukuSettings.getPreferences().getBoolean(KEY_LIQUID_GLASS, false);
    }

    public static boolean isLiquidGlassBlurEnabled(Context context) {
        return ShizukuSettings.getPreferences().getBoolean(KEY_LIQUID_GLASS_BLUR, true);
    }

    public static boolean isLiquidGlassRefractionEnabled(Context context) {
        return ShizukuSettings.getPreferences().getBoolean(KEY_LIQUID_GLASS_REFRACTION, true);
    }

    public static boolean isLiquidGlassSheenEnabled(Context context) {
        return ShizukuSettings.getPreferences().getBoolean(KEY_LIQUID_GLASS_SHEEN, true);
    }

    public static String getTheme(Context context) {
        if (isBlackNightTheme(context)
                && ResourceUtils.isNightMode(context.getResources().getConfiguration()))
            return THEME_BLACK;

        return ShizukuSettings.getPreferences().getString(KEY_LIGHT_THEME, THEME_DEFAULT);
    }

    @StyleRes
    public static int getThemeStyleRes(Context context) {
        switch (getTheme(context)) {
            case THEME_BLACK:
                return R.style.ThemeOverlay_Black;
            case THEME_DEFAULT:
            default:
                return R.style.ThemeOverlay;
        }
    }
}
