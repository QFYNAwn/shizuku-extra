package rikka.shizuku.server;

import android.app.ActivityThread;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextHidden;
import android.ddm.DdmHandleAppName;
import android.os.Build;
import android.os.IBinder;
import android.os.UserHandle;
import android.os.UserHandleHidden;
import android.util.Log;
import android.util.Pair;

import androidx.annotation.Nullable;

import dev.rikka.tools.refine.Refine;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public class UserService {

    private static String TAG;

    public static void setTag(String tag) {
        UserService.TAG = tag;
    }

    @Nullable
    public static Pair<IBinder, String> create(String[] args) {
        String name = null;
        String token = null;
        String pkg = null;
        String cls = null;
        int uid = -1;

        for (String arg : args) {
            if (arg.startsWith("--debug-name=")) {
                name = arg.substring(13);
            } else if (arg.startsWith("--token=")) {
                token = arg.substring(8);
            } else if (arg.startsWith("--package=")) {
                pkg = arg.substring(10);
            } else if (arg.startsWith("--class=")) {
                cls = arg.substring(8);
            } else if (arg.startsWith("--uid=")) {
                uid = Integer.parseInt(arg.substring(6));
            }
        }

        int userId = uid / 100000;
        String processName = name != null ? name : pkg + ":user_service";

        Log.i(TAG, String.format("starting service %s/%s...", pkg, cls));

        try {
            ActivityThread activityThread = ActivityThread.systemMain();
            Context systemContext = activityThread.getSystemContext();

            DdmHandleAppName.setAppName(processName, userId);

            UserHandle userHandle = Refine.unsafeCast(UserHandleHidden.of(userId));
            int flags = Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY;
            Context context = Refine.<ContextHidden>unsafeCast(systemContext)
                    .createPackageContextAsUser(pkg, flags, userHandle);

            Field mPackageInfo = context.getClass().getDeclaredField("mPackageInfo");
            mPackageInfo.setAccessible(true);
            Object loadedApk = mPackageInfo.get(context);

            Application application = null;
            try {
                // Android 17's ActivityThread.currentPackageName() and some OEMs
                // consult ActivityThread.mBoundApplication while making the Application.
                // systemMain() leaves it null, so provide the minimal bind data first.
                if (Build.VERSION.SDK_INT >= 37) {
                    prepareAppBindData(activityThread, loadedApk, processName);
                }

                Method makeApplication = loadedApk.getClass().getDeclaredMethod("makeApplication", boolean.class, Instrumentation.class);
                application = (Application) makeApplication.invoke(loadedApk, true, null);
                Field mInitialApplication = activityThread.getClass().getDeclaredField("mInitialApplication");
                mInitialApplication.setAccessible(true);
                mInitialApplication.set(activityThread, application);
            } catch (Throwable tr) {
                Log.w(TAG, "Unable to initialize application; using package context for user service", tr);
            }

            ClassLoader classLoader = application != null ? application.getClassLoader() : context.getClassLoader();
            Class<?> serviceClass = classLoader.loadClass(cls);
            IBinder service;
            try {
                Constructor<?> constructorWithContext = serviceClass.getConstructor(Context.class);
                service = (IBinder) constructorWithContext.newInstance(application != null ? application : context);
            } catch (ReflectiveOperationException ignored) {
                service = (IBinder) serviceClass.getConstructor().newInstance();
            }
            return new Pair<>(service, token);
        } catch (Throwable tr) {
            Log.e(TAG, String.format("unable to start service %s/%s...", pkg, cls), tr);
            return null;
        }
    }

    private static void prepareAppBindData(ActivityThread activityThread, Object loadedApk, String processName) {
        try {
            Class<?> appBindDataClass = Class.forName("android.app.ActivityThread$AppBindData");
            Constructor<?> constructor = appBindDataClass.getDeclaredConstructor();
            constructor.setAccessible(true);
            Object appBindData = constructor.newInstance();

            setAppBindDataField(appBindDataClass, appBindData, "processName", processName);

            Object appInfo = null;
            try {
                appInfo = loadedApk.getClass().getMethod("getApplicationInfo").invoke(loadedApk);
            } catch (Throwable ignored) {
                Field mApplicationInfo = loadedApk.getClass().getDeclaredField("mApplicationInfo");
                mApplicationInfo.setAccessible(true);
                appInfo = mApplicationInfo.get(loadedApk);
            }
            setAppBindDataField(appBindDataClass, appBindData, "appInfo", appInfo);

            try {
                Object compatInfo = Class.forName("android.content.res.CompatibilityInfo")
                        .getField("DEFAULT_COMPATIBILITY_INFO").get(null);
                setAppBindDataField(appBindDataClass, appBindData, "compatInfo", compatInfo);
            } catch (Throwable ignored) {
            }

            Field mBoundApplication = activityThread.getClass().getDeclaredField("mBoundApplication");
            mBoundApplication.setAccessible(true);
            mBoundApplication.set(activityThread, appBindData);
        } catch (Throwable tr) {
            Log.w(TAG, "Unable to prepare AppBindData", tr);
        }
    }

    private static void setAppBindDataField(Class<?> appBindDataClass, Object appBindData, String fieldName, Object value) {
        if (value == null) {
            return;
        }
        try {
            Field field = appBindDataClass.getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(appBindData, value);
        } catch (Throwable ignored) {
        }
    }
}
