package moe.shizuku.manager;

import android.app.ActivityThread;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.os.Build;
import android.text.TextUtils;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;

import java.lang.annotation.Retention;
import java.util.Locale;

import moe.shizuku.manager.utils.EmptySharedPreferencesImpl;
import moe.shizuku.manager.utils.EnvironmentUtils;

import static java.lang.annotation.RetentionPolicy.SOURCE;

public class ShizukuSettings {

    public static final String NAME = "settings";
    public static final String NIGHT_MODE = "night_mode";
    public static final String LANGUAGE = "language";
    public static final String KEEP_START_ON_BOOT = "start_on_boot";
    public static final String WATCHDOG_ENABLED = "watchdog_enabled";
    public static final String TERMINAL_ADB_SHELL_UID_2000 = "terminal_adb_shell_uid_2000";
    public static final String ROOT_START_ADB_SHELL = "root_start_adb_shell";
    private static final String WATCHDOG_USER_STOPPED = "watchdog_user_stopped";

    private static SharedPreferences sPreferences;

    public static SharedPreferences getPreferences() {
        return sPreferences;
    }

    @NonNull
    private static Context getSettingsStorageContext(@NonNull Context context) {
        Context storageContext;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            storageContext = context.createDeviceProtectedStorageContext();
        } else {
            storageContext = context;
        }

        storageContext = new ContextWrapper(storageContext) {
            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                try {
                    return super.getSharedPreferences(name, mode);
                } catch (IllegalStateException e) {
                    // SharedPreferences in credential encrypted storage are not available until after user is unlocked
                    return new EmptySharedPreferencesImpl();
                }
            }
        };

        return storageContext;
    }

    public static void initialize(Context context) {
        if (sPreferences == null) {
            sPreferences = getSettingsStorageContext(context)
                    .getSharedPreferences(NAME, Context.MODE_PRIVATE);
        }
    }

    @IntDef({
            LaunchMethod.UNKNOWN,
            LaunchMethod.ROOT,
            LaunchMethod.ADB,
    })
    @Retention(SOURCE)
    public @interface LaunchMethod {
        int UNKNOWN = -1;
        int ROOT = 0;
        int ADB = 1;
    }

    @LaunchMethod
    public static int getLastLaunchMode() {
        return getPreferences().getInt("mode", LaunchMethod.UNKNOWN);
    }

    public static void setLastLaunchMode(@LaunchMethod int method) {
        getPreferences().edit().putInt("mode", method).apply();
    }

    public static boolean isWatchdogEnabled() {
        return getPreferences().getBoolean(WATCHDOG_ENABLED, false);
    }

    public static void setWatchdogEnabled(boolean enabled) {
        getPreferences().edit().putBoolean(WATCHDOG_ENABLED, enabled).apply();
    }

    public static boolean isTerminalAdbShellUid2000Enabled() {
        return getPreferences().getBoolean(TERMINAL_ADB_SHELL_UID_2000, false);
    }

    public static void setTerminalAdbShellUid2000Enabled(boolean enabled) {
        getPreferences().edit().putBoolean(TERMINAL_ADB_SHELL_UID_2000, enabled).apply();
    }

    public static boolean isRootStartAdbShellEnabled() {
        return getPreferences().getBoolean(ROOT_START_ADB_SHELL, false);
    }

    public static void setRootStartAdbShellEnabled(boolean enabled) {
        getPreferences().edit().putBoolean(ROOT_START_ADB_SHELL, enabled).apply();
    }

    public static boolean isWatchdogUserStopped() {
        return getPreferences().getBoolean(WATCHDOG_USER_STOPPED, false);
    }

    public static void setWatchdogUserStopped(boolean stopped) {
        getPreferences().edit().putBoolean(WATCHDOG_USER_STOPPED, stopped).apply();
    }

    @AppCompatDelegate.NightMode
    public static int getNightMode() {
        int defValue = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        if (EnvironmentUtils.isWatch(ActivityThread.currentActivityThread().getApplication())) {
            defValue = AppCompatDelegate.MODE_NIGHT_YES;
        }
        return getPreferences().getInt(NIGHT_MODE, defValue);
    }

    public static Locale getLocale() {
        String tag = getPreferences().getString(LANGUAGE, null);
        if (TextUtils.isEmpty(tag) || "SYSTEM".equals(tag)) {
            return Locale.getDefault();
        }
        return Locale.forLanguageTag(tag);
    }
}
