# Shizuku Extra

**English** | [简体中文](README.zh-CN.md)

> 中文简介：Shizuku Extra 是 Android 上 Shizuku 的独立分支，提供液态玻璃界面与外观定制、内置终端（普通用户 / ADB / ADB Root / Root，支持可选 UID 2000 降权）、可搜索并优先显示 API 应用的全部应用授权、Root 启动自动降权为 ADB Shell（UID 2000），以及可选的服务看门狗（Root/ADB 启动自动恢复）。完整中文说明见 [README.zh-CN.md](README.zh-CN.md)。

Shizuku Extra is an independently versioned fork of [Shizuku](https://github.com/RikkaApps/Shizuku) for Android. It keeps Shizuku's privileged-app model while adding a clearer Liquid Glass interface with appearance customization, a built-in terminal with User, ADB, ADB Root, and Root modes, all-app authorization with search and API-app pinning, an optional root-start auto-downgrade to ADB Shell (UID 2000), and a service watchdog that restarts a stopped service using its last start method.

The latest stable release is **v1.0.9**. The first stable release, v1.0.0, was renamed from v0.1.0beta.

## Highlights

- **Liquid Glass UI**: transparent glass surfaces, a translucent app bar instead of a solid top block, live backdrop blur with separate Gaussian blur and refraction switches (Android 12+/13+), plus bottom Home / Terminal navigation with a horizontal slide transition.
- **Flowing light**: a switchable slow light sweep across the Liquid Glass surface.
- **Swipe navigation**: swipe left or right over the Home card list or Terminal content to switch between Home and Terminal.
- **Terminal**: User, ADB, ADB Root, and Root modes; a prompt that shows the current directory and the top-right UID; terminal sessions survive tab switches; `su` switches to Root, and `exit` steps back to the previous shell, then to User. An optional switch under Settings → Terminal runs ADB Root as UID 2000 (shell) when the service is started with root; Root mode is unaffected.
- **Root start downgrade**: under Settings → Startup, a root-started service can permanently drop to UID 2000. The Home status and authorization page then use ADB Shell and ADB authorization only, while terminal modes stay unchanged. Toggling the setting restarts the service.
- **Appearance**: custom theme colors generated from a picked color, plus a custom background image.
- **Service watchdog**: optional watchdog under Settings → Startup that restarts the Shizuku service when it is stopped or frozen, using root or wireless ADB according to the last start method. It keeps a persistent notification, provides a battery-optimization shortcut, and pauses after you stop the service manually.
- **App authorization**: every installed app is shown in the authorization list, with search, All / Authorized / Unauthorized filters, and authorized apps pinned first, then apps that declare a Shizuku API permission, with user apps before system apps within each group. The ADB-start and root-start buttons follow the current Shizuku start mode; apps must declare a Shizuku API permission to use the grant, otherwise a warning is shown.
- **Android 16 wireless debugging fixes**: pairing and start discovery work when adbd advertises its Wi-Fi address instead of 127.0.0.1, and the required local network / Nearby Devices permission is requested. The USB/computer ADB start path does not need that permission.
- **Independent package**: `io.github.qfynawn.shizukuextra`, so it can be installed alongside the official Shizuku app. Run only one Shizuku service at a time because the authorization configuration is shared.
- **In-app information**: "Learn Shizuku Extra" opens an in-app introduction, and the About dialog links to this repository.

See [Releases](https://github.com/QFYNAwn/shizuku-extra/releases) for APKs, and [BETA.md](BETA.md) for signing and release instructions.

## Background

When developing apps that requires root, the most common method is to run some commands in the su shell. For example, there is an app that uses the `pm enable/disable` command to enable/disable components.

This method has very big disadvantages:

1. **Extremely slow** (Multiple process creation)
2. Needs to process texts (**Super unreliable**)
3. The possibility is limited to available commands
4. Even if ADB has sufficient permissions, the app requires root privileges to run

Shizuku uses a completely different way. See detailed description below.

## Download

See [GitHub Releases](https://github.com/QFYNAwn/shizuku-extra/releases).

## How does Shizuku work?

First, we need to talk about how app use system APIs. For example, if the app wants to get installed apps, we all know we should use `PackageManager#getInstalledPackages()`. This is actually an interprocess communication (IPC) process of the app process and system server process, just the Android framework did the inner works for us.

Android uses `binder` to do this type of IPC. `Binder` allows the server-side to learn the uid and pid of the client-side, so that the system server can check if the app has the permission to do the operation.

Usually, if there is a "manager" (e.g., `PackageManager`) for apps to use, there should be a "service" (e.g., `PackageManagerService`) in the system server process. We can simply think if the app holds the `binder` of the "service", it can communicate with the "service". The app process will receive binders of system services on start.

Shizuku guides users to run a process, Shizuku server, with root or ADB first. When the app starts, the `binder` to Shizuku server will also be sent to the app.

The most important feature Shizuku provides is something like be a middle man to receive requests from the app, sent them to the system server, and send back the results. You can see the `transactRemote` method in `rikka.shizuku.server.ShizukuService` class, and `moe.shizuku.api.ShizukuBinderWrapper` class for the detail.

So, we reached our goal, to use system APIs with higher permission. And to the app, it is almost identical to the use of system APIs directly.

## Developer guide

### API & sample

https://github.com/RikkaApps/Shizuku-API

### Migrating from pre-v11

> Existing applications still works, of course.

https://github.com/RikkaApps/Shizuku-API#migration-guide-for-existing-applications-use-shizuku-pre-v11

### Attention

1. ADB permissions are limited

   ADB has limited permissions and different on various system versions. You can see permissions granted to ADB [here](https://github.com/aosp-mirror/platform_frameworks_base/blob/master/packages/Shell/AndroidManifest.xml).

   Before calling the API, you can use `ShizukuService#getUid` to check if Shizuku is running user ADB, or use `ShizukuService#checkPermission` to check if the server has sufficient permissions.

2. Hidden API limitation from Android 9

   As of Android 9, the usage of the hidden APIs is limited for normal apps. Please use other methods (such as <https://github.com/LSPosed/AndroidHiddenApiBypass>).

3. Android 8.0 & ADB

   At present, the way Shizuku service gets the app process is to combine `IActivityManager#registerProcessObserver` and `IActivityManager#registerUidObserver` (26+) to ensure that the app process will be sent when the app starts. However, on API 26, ADB lacks permissions to use `registerUidObserver`, so if you need to use Shizuku in a process that might not be started by an Activity, it is recommended to trigger the send binder by starting a transparent activity.

4. Direct use of `transactRemote` requires attention

   * The API may be different under different Android versions, please be sure to check it carefully. Also, the `android.app.IActivityManager` has the aidl form in API 26 and later, and `android.app.IActivityManager$Stub` exists only on API 26.

   * `SystemServiceHelper.getTransactionCode` may not get the correct transaction code, such as `android.content.pm.IPackageManager$Stub.TRANSACTION_getInstalledPackages` does not exist on API 25 and there is `android.content.pm.IPackageManager$Stub.TRANSACTION_getInstalledPackages_47` (this situation has been dealt with, but it is not excluded that there may be other circumstances). This problem is not encountered with the `ShizukuBinderWrapper` method.

## Developing Shizuku itself

### Build

- Clone with `git clone --recurse-submodules`
- Run gradle task `:manager:assembleDebug` or `:manager:assembleRelease`

The `:manager:assembleDebug` task generates a debuggable server. You can attach a debugger to `shizuku_server` to debug the server. Be aware that, in Android Studio, "Run/Debug configurations" - "Always install with package manager" should be checked, so that the server will use the latest code.

## License

All code files in this project are licensed under Apache 2.0

Under Apache 2.0 section 6, specifically:

* You are **FORBIDDEN** to use `manager/src/main/res/mipmap*/ic_launcher*.png` image files, unless for displaying Shizuku itself.

* You are **FORBIDDEN** to use `Shizuku` as app name or use `moe.shizuku.privileged.api` as application id or declare `moe.shizuku.manager.permission.*` permission.
