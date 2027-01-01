# Shizuku Extra

[English](README.md) | **简体中文**

Shizuku Extra 是 Android 上 [Shizuku](https://github.com/RikkaApps/Shizuku) 的独立版本分支。它保留 Shizuku 的特权应用模型，同时增加了更清透的液态玻璃界面与外观定制、内置终端（普通用户 / ADB / ADB Root / Root，支持可选 UID 2000 降权）、可搜索并优先显示 API 应用的全部应用授权、Root 启动自动降权为 ADB Shell（UID 2000），以及可选的服务看门狗（Root/ADB 启动自动恢复）。

最新正式版为 **v1.0.9**。首个正式版 v1.0.0 由 v0.1.0beta 改名而来。

## 功能亮点

- **液态玻璃界面**：透明玻璃表面、半透明标题栏（不再是顶部黑块）、Android 12+ 实时背景模糊（可分别开关高斯模糊和折射效果，折射需 Android 13+），以及带横向滑动动画的底部“首页 / 终端”导航。
- **流光效果**：可开关的液态玻璃缓慢流光。
- **滑动切换**：在首页卡片列表或终端内容上左右滑动即可切换首页和终端。
- **终端**：普通用户、ADB、ADB Root 和 Root 模式；提示符显示当前目录，右上角显示当前 UID；切换标签时终端会话保持；`su` 切换到 Root，`exit` 逐级退回之前的 Shell 直至普通用户。设置 → 终端中的开关可选择在服务以 Root 启动时让 ADB Root 降为 UID 2000（shell），Root 模式不受影响。
- **Root 启动自动降权**：设置 → 启动中可让以 Root 启动的服务永久降为 UID 2000。首页状态和授权页随后显示为 ADB Shell，授权页只允许 ADB 授权；终端模式保持不变。切换该开关会重启服务。
- **外观**：根据所选颜色生成的自定义主题色，以及自定义背景图。
- **服务看门狗**：在设置 → 启动中可选开启；Shizuku 服务被停止或冻结后，按上次启动方式（Root 或无线 ADB）自动重启。运行时常驻通知，提供后台保活（关闭电池优化）入口；手动停止服务后会暂停自动重启。
- **应用授权**：授权列表显示所有已安装应用，支持搜索、全部 / 已授权 / 未授权筛选，已授权应用置顶，其次为声明了 Shizuku API 权限的应用（组内用户应用在前，系统应用在后）；提供“ADB 启动授权”和“Root 启动授权”按钮，按当前 Shizuku 启动方式生效；应用需声明 Shizuku API 权限才能使用，否则会显示提示。
- **Android 16 无线调试修复**：当 adbd 广播 Wi-Fi 地址而不是 127.0.0.1 时，配对和启动发现仍可使用，并会请求所需的本地网络 / 附近设备权限。通过 USB/电脑 ADB 启动不需要该权限。
- **独立包名**：`io.github.qfynawn.shizukuextra`，可与官方 Shizuku 同时安装。因为授权配置共用，请同时只运行一个 Shizuku 服务。
- **应用内信息**：“了解 Shizuku Extra”打开应用内简介，“关于”对话框链接到此仓库。

从 [Releases](https://github.com/QFYNAwn/shizuku-extra/releases) 下载 APK；发布与签名说明见 [BETA.md](BETA.md)。

## 背景

在开发需要 root 的应用时，最常见的做法是在 su shell 中运行一些命令。例如，某个应用使用 `pm enable/disable` 命令启用或禁用组件。

这种做法有很大的缺点：

1. **非常慢**（需要创建多个进程）
2. 需要处理文本输出（**非常不可靠**）
3. 只能使用系统中已有的命令
4. 即使 ADB 有足够权限，应用仍需要 root 权限才能执行

Shizuku 使用一种完全不同的方式。详见下文。

## 下载

见 [GitHub Releases](https://github.com/QFYNAwn/shizuku-extra/releases)。

## Shizuku 是如何工作的？

首先，需要说明应用如何使用系统 API。例如，如果应用想获取已安装的应用列表，通常应该使用 `PackageManager#getInstalledPackages()`。这实际上是应用进程与系统服务进程之间的进程间通信（IPC），Android framework 已经为我们完成了内部工作。

Android 使用 `binder` 完成这类 IPC。`Binder` 允许服务端获知客户端的 uid 和 pid，从而让系统服务检查应用是否有执行该操作的权限。

通常，如果应用有可用的 manager（例如 `PackageManager`），系统服务进程中就应当有对应的 service（例如 `PackageManagerService`）。可以简单地认为：如果应用持有 service 的 `binder`，就能与 service 通信。应用进程启动时会收到系统服务的 binder。

Shizuku 引导用户先以 root 或 ADB 身份运行一个进程，即 Shizuku server。当应用启动时，Shizuku server 的 `binder` 也会被发送给应用。

Shizuku 提供的最重要功能就像中间人：接收应用的请求，转发给系统服务，再把结果返回。相关实现可查看 `rikka.shizuku.server.ShizukuService` 类中的 `transactRemote` 方法，以及 `moe.shizuku.api.ShizukuBinderWrapper` 类。

这样，应用就能以更高权限使用系统 API，而对应用而言，使用方式几乎与直接使用系统 API 相同。

## 开发者指南

### API 与示例

https://github.com/RikkaApps/Shizuku-API

### 从 pre-v11 迁移

> 现有应用当然仍然可以继续工作。

https://github.com/RikkaApps/Shizuku-API#migration-guide-for-existing-applications-use-shizuku-pre-v11

### 注意事项

1. ADB 权限受限

   ADB 的权限有限，并且不同 Android 版本有所不同。可以在[这里](https://github.com/aosp-mirror/platform_frameworks_base/blob/master/packages/Shell/AndroidManifest.xml)查看授予 ADB 的权限。

   在调用 API 前，可以使用 `ShizukuService#getUid` 检查 Shizuku 是否以 ADB 用户运行，或使用 `ShizukuService#checkPermission` 检查 server 是否具有足够的权限。

2. Android 9 的隐藏 API 限制

   从 Android 9 开始，普通应用对隐藏 API 的使用受到限制。请使用其他方法，例如 <https://github.com/LSPosed/AndroidHiddenApiBypass>。

3. Android 8.0 与 ADB

   目前，Shizuku 获知应用进程的方式是结合使用 `IActivityManager#registerProcessObserver` 与（Android 8.0+）`IActivityManager#registerUidObserver`，以确保应用进程启动时能收到 binder。然而，在 API 26 上，ADB 没有权限使用 `registerUidObserver`；因此，如果需要在可能不是由 Activity 启动的进程中通过 Shizuku 工作，建议通过启动一个透明 Activity 来触发 binder 发送。

4. 直接使用 `transactRemote` 时需要注意

   * 不同 Android 版本下的 API 可能不同，请务必仔细检查。此外，在 API 26 及更高版本中，`android.app.IActivityManager` 有 AIDL 形式；API 26 以下还存在 `android.app.IActivityManager$Stub`。

   * `SystemServiceHelper.getTransactionCode` 可能无法获取正确的 transaction code。例如，`android.content.pm.IPackageManager$Stub.TRANSACTION_getInstalledPackages` 在 API 25 上不存在，而是存在 `android.content.pm.IPackageManager$Stub.TRANSACTION_getInstalledPackages_47`（这种情况已经处理，但不排除还有其它情况）。使用 `ShizukuBinderWrapper` 方法时不会遇到该问题。

## 开发 Shizuku Extra 本身

### 构建

- 使用 `git clone --recurse-submodules` 克隆仓库
- 运行 Gradle 任务 `:manager:assembleDebug` 或 `:manager:assembleRelease`

`:manager:assembleDebug` 任务会生成可调试的 server。你可以把调试器附加到 `shizuku_server` 上调试 server。注意，在 Android Studio 中应勾选 “Run/Debug configurations” 里的 “Always install with package manager”，以便 server 使用最新代码。

## 许可

本项目的所有代码文件均采用 Apache 2.0 许可。

根据 Apache 2.0 第 6 条，特别禁止：

* 除非用于显示 Shizuku 本身，否则**禁止**使用 `manager/src/main/res/mipmap*/ic_launcher*.png` 图片文件。

* **禁止**使用 `Shizuku` 作为应用名称，或使用 `moe.shizuku.privileged.api` 作为 application id，或声明 `moe.shizuku.manager.permission.*` 权限。

本中文翻译仅供参考；如与英文原版或 [LICENSE](LICENSE) 有差异，以英文版本为准。
