# Shizuku Extra

**English** | [简体中文](README.zh-CN.md)

> Source / 源仓库: [RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku)

Shizuku Extra is an independent fork of RikkaApps/Shizuku. It adds a Liquid Glass interface and appearance customization, a built-in terminal with optional ADB Root UID 2000 mode, a root-start auto-downgrade to ADB Shell (UID 2000), searchable application authorization with API-app pinning, and a root/ADB service watchdog.

The latest stable release is **v1.0.9**.

## Shizuku Extra additions

- **Liquid Glass UI and appearance**: transparent glass surfaces, a translucent app bar, live backdrop blur with separate Gaussian blur and refraction switches (Android 12+/13+), a flowing-light sweep, custom theme colors, a custom background image, and a Home / Terminal slide transition.
- **Swipe navigation**: swipe left or right over the Home card list or Terminal content to switch screens.
- **Built-in terminal**: User, ADB, ADB Root, and Root modes; directory and UID display; sessions survive tab switches; `su` switches to Root and `exit` returns to the previous shell. Settings → Terminal can run ADB Root as UID 2000 while the service is started with root.
- **Root-start downgrade**: Settings → Startup can permanently start a root-started service as UID 2000. The Home status and authorization page then use ADB Shell and ADB authorization only, while terminal modes stay unchanged. Toggling the switch restarts the service.
- **Service watchdog**: Settings → Startup can restart a stopped or frozen service using the last start method (root or wireless ADB), with a persistent notification, fallback checks, a battery-optimization shortcut, and pause after a manual stop.
- **Application authorization**: all installed apps are listed with search, All / Authorized / Unauthorized filters, authorized and API-declaring apps pinned first, a loading spinner, current-start-mode authorization buttons, and a warning for apps without a Shizuku API permission. The Home authorized count refreshes after changes, and list loading is faster through cached package, label, and authorization data.
- **Home service card**: shows the Shizuku Extra app version.
- **In-app introduction**: "Learn Shizuku Extra" opens an introduction, and the About dialog links to this repository.

## Download

APKs are on [GitHub Releases](https://github.com/QFYNAwn/shizuku-extra/releases). Signing and release steps are in [BETA.md](BETA.md).

## Source

Shizuku Extra is based on [RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku). This page lists only additions and differences; see the source repository for Shizuku's base features, architecture, API, and developer documentation.

## Building Shizuku Extra

- Clone with `git clone --recurse-submodules`
- Run the Gradle task `:manager:assembleDebug` or `:manager:assembleRelease`

The `:manager:assembleDebug` task generates a debuggable server. You can attach a debugger to `shizuku_server` to debug the server. Be aware that, in Android Studio, "Run/Debug configurations" - "Always install with package manager" should be checked so that the server uses the latest code.

## License

All code files in this project are licensed under Apache 2.0

Under Apache 2.0 section 6, specifically:

* You are **FORBIDDEN** to use `manager/src/main/res/mipmap*/ic_launcher*.png` image files, unless for displaying Shizuku itself.

* You are **FORBIDDEN** to use `Shizuku` as app name or use `moe.shizuku.privileged.api` as application id or declare `moe.shizuku.manager.permission.*` permission.
