# Shizuku Extra

[English](README.md) | **简体中文**

> 源仓库 / Source: [RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku)

Shizuku Extra 是 RikkaApps/Shizuku 的独立分支。它新增了液态玻璃界面与外观定制、内置终端（ADB Root 可选 UID 2000 模式）、Root 启动自动降权为 ADB Shell（UID 2000）、可搜索并优先显示 API 应用的应用授权，以及 Root/ADB 服务看门狗。

最新正式版为 **v1.0.9**。

## Shizuku Extra 新增功能

- **液态玻璃界面与外观**：透明玻璃表面、半透明标题栏、Android 12+/13+ 实时背景模糊（可分别开关高斯模糊和折射）、流光效果、自定义主题色、自定义背景图，以及首页 / 终端的滑动切换。
- **滑动切换**：在首页卡片列表或终端内容上左右滑动即可切换首页与终端。
- **内置终端**：普通用户、ADB、ADB Root 和 Root 模式；显示当前目录与右上角 UID；切换标签时终端会话保持；`su` 切换到 Root，`exit` 逐级退回。服务以 Root 启动时，设置 → 终端可让 ADB Root 以 UID 2000 运行。
- **Root 启动自动降权**：设置 → 启动可让以 Root 启动的服务永久以 UID 2000 运行。此后首页状态和授权页使用 ADB Shell，授权页只允许 ADB 授权；终端模式保持不变。切换开关会重启服务。
- **服务看门狗**：设置 → 启动可在服务停止或冻结后按上次启动方式（Root 或无线 ADB）自动重启，并提供常驻通知、周期兜底检查、关闭电池优化入口；手动停止服务后会暂停自动重启。
- **应用授权**：列出所有已安装应用，支持搜索、全部 / 已授权 / 未授权筛选；已授权应用和声明 Shizuku API 的应用优先置顶；显示加载动画、当前启动方式对应的授权按钮，并对未声明 API 权限的应用给出提示。首页授权数量会在授权变化后自动刷新，应用包、名称和授权状态缓存会加快列表加载。
- **首页服务卡片**：显示 Shizuku Extra 应用版本。
- **应用内说明**：“了解 Shizuku Extra”提供应用内介绍，“关于”对话框链接到此仓库。

## 下载

APK 见 [GitHub Releases](https://github.com/QFYNAwn/shizuku-extra/releases)；签名与发布流程见 [BETA.md](BETA.md)。

## 源仓库

Shizuku Extra 基于 [RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku)。本页只列出新增与差异；Shizuku 的基础功能、架构、API 与开发文档请查看源仓库。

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
