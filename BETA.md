# Shizuku Extra 发布与安装说明

此仓库是从 RikkaApps/Shizuku 迁移过来的独立仓库，不再处于 GitHub fork network 中。应用使用独立包名 `io.github.qfynawn.shizukuextra` 和独立权限命名空间。

正式版由 `.github/workflows/release.yml` 构建并发布为 GitHub Release；beta 由 `.github/workflows/beta-release.yml` 构建并发布为预发布。发布后的 Releases 对所有人可见，可直接下载 APK。

## 一次性准备：签名

正式版和 beta 包共用同一套独立签名密钥，不能使用官方 Shizuku 的签名。正式版必须继续使用已有密钥，否则会破坏覆盖安装；请妥善保存 keystore（不要提交到仓库）：

```bash
keytool -genkeypair -v \
  -keystore shizuku-extra-beta.jks -storetype JKS \
  -alias shizuku-extra-beta \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Shizuku Extra Beta" \
  -storepass '<store-password>' -keypass '<key-password>'

base64 < shizuku-extra-beta.jks | tr -d '\n' > shizuku-extra-beta.jks.b64
```

然后在仓库的 **Settings → Secrets and variables → Actions** 添加 4 个 Repository secrets：

| Secret | 值 |
| --- | --- |
| `BETA_KEYSTORE` | `shizuku-extra-beta.jks.b64` 的内容 |
| `BETA_KEYSTORE_PASSWORD` | `<store-password>` |
| `BETA_KEY_ALIAS` | `shizuku-extra-beta` |
| `BETA_KEY_PASSWORD` | `<key-password>` |

也可以用 GitHub CLI（把仓库名换成实际地址）：

```bash
gh secret set BETA_KEYSTORE --repo QFYNAwn/shizuku-extra < shizuku-extra-beta.jks.b64
gh secret set BETA_KEYSTORE_PASSWORD --repo QFYNAwn/shizuku-extra --body '<store-password>'
gh secret set BETA_KEY_ALIAS --repo QFYNAwn/shizuku-extra --body 'shizuku-extra-beta'
gh secret set BETA_KEY_PASSWORD --repo QFYNAwn/shizuku-extra --body '<key-password>'
```

同时确认仓库的 **Settings → Actions → General** 已允许运行 Actions。

这些 secret 同时供正式版和 beta 工作流使用。

## 发布正式版

1. 把根目录 `build.gradle` 的 `versionName` 设为与 tag 相同的正式版本号（例如 `v1.0.9`），提交并推送到默认分支。
2. 在仓库打开 **Actions → Release → Run workflow**，填写 tag（例如 `v1.0.9`）。工作流会校验 tag 与 `versionName` 一致，并拒绝已存在的 tag 或 Release。
3. 工作流会用现有签名密钥构建 `:manager:assembleRelease`，上传 `shizuku-extra-<tag>.apk` artifact，并创建同名 tag 和**正式 Release**（标记为 latest，不是 prerelease）。
4. 或使用命令行触发：

```bash
gh workflow run release.yml --repo QFYNAwn/shizuku-extra --ref master -f tag=v1.0.9
gh run watch --repo QFYNAwn/shizuku-extra
```

## 发布 beta

1. 把改动推送到仓库的**默认分支**（通常是 `master`）。`workflow_dispatch` 工作流必须存在于默认分支，Actions 页面才会出现 **Run workflow** 按钮。
2. 在仓库打开 **Actions → Beta release → Run workflow**，填写 tag（必须包含 `beta`，例如 `beta-1` 或 `v1.1.0beta4.0`）。
3. 工作流会：
   - 用现有签名密钥构建 `:manager:assembleRelease`；
   - 上传 `shizuku-extra-<tag>.apk` artifact；
   - 创建同名 tag 和 **prerelease**，并附上 APK 与安装说明。
4. 或使用命令行触发：

```bash
gh workflow run beta-release.yml --repo QFYNAwn/shizuku-extra --ref master -f tag=v1.1.0beta4.0
gh run watch --repo QFYNAwn/shizuku-extra
```

每次发布请使用新的 tag 和新的提交（APK 的 versionCode 来自 git 提交数）。tag 已存在时工作流会直接失败，不会覆盖已有 Release。

应用的显示版本在根目录 `build.gradle` 的 `versionName` 中维护，当前为 `v1.1.0beta3.0`；`versionCode` 保持递增，便于覆盖安装之前的版本。

普通 push 由 `.github/workflows/app.yml` 负责编译检查；这个工作流在非上游仓库上不会尝试使用官方的签名 secrets，release 会退回 debug 签名，仅用于验证能编译通过。

## 安装说明

- 发布包使用独立包名 `io.github.qfynawn.shizukuextra` 和独立签名，**可以和官方 Shizuku 同时安装**，不需要卸载官方版。
- 应用授权页加载应用列表时显示不定进度加载动画和“正在加载应用…”提示。
- 从应用授权页返回首页时，首页的已授权应用数量会自动重新统计并刷新。
- 新增可选**服务看门狗**（设置 → 启动）：服务被停止或冻结后，按上次启动方式（Root 或无线 ADB）自动拉起；运行时会显示常驻通知，并提供关闭电池优化的“后台保活”入口。手动停止服务会暂停看门狗，直到下次启动服务。
- 应用授权页显示**所有已安装应用**，支持搜索、全部 / 已授权 / 未授权筛选，已授权应用置顶，其次为声明了 Shizuku API 权限的应用（组内用户应用在前，系统应用在后）。应用包信息、名称和授权状态会缓存，应用安装/更新或服务变化时自动失效，以加快列表加载。每个应用有“ADB 启动授权”和“Root 启动授权”两个按钮；只有与当前 Shizuku 启动身份一致的按钮可执行授权，另一个会提示当前启动方式。授权状态只有一份，应用需声明 Shizuku API 权限（自有或官方）才能实际使用；未声明时会显示提示。
- 升级后需要**停止 Shizuku Extra 服务，再用 root/ADB 重新启动**，并在目标应用中重新启动/强制停止后重开，让应用接收新的 binder。
- 看门狗：ADB 自动重启需要无线调试可用并且本机保存有已配对密钥；通过电脑 USB ADB 启动且没有无线配对信息时，ADB 模式可能无法自动恢复。Root 自动重启需要 root 授权。手动停止服务会暂停自动重启；重新启动服务后恢复。
- 看门狗依赖常驻通知和系统定时检查；设备重启后由现有“开机启动（root）”入口恢复监视（该入口被关闭时，重启后需重新打开应用）。如果系统强制停止整个应用，看门狗也会失效。
- 官方 Shizuku 与 Shizuku Extra **共用授权配置文件**，并且都会向应用发送 binder；请只运行其中一个服务。如果官方 Shizuku 服务正在运行，请先停止它，再重新启动 Shizuku Extra 和目标应用。
- 如果系统没有安装官方 Shizuku，官方 API 权限可能只存在于应用声明中，Android 运行时权限检查可能仍返回未授予；现代 Shizuku API 使用服务端授权，不受此影响。
- 无线调试：在启用本地网络保护的系统上，Android 16+ 首次配对或启动时会请求“附近设备”/本地网络权限；如果拒绝，需要在应用设置中允许，否则配对服务搜索或连接可能失败。该权限不影响通过连接电脑启动（`adb shell` 方式）。
- 无线调试：即使无线调试服务只绑定到设备 Wi-Fi 地址而不是 127.0.0.1，也会找到配对/连接服务，并使用发现到的主机地址进行配对或启动。
- 首页底部的“了解 Shizuku Extra”打开应用内简介；右上角三点菜单的“关于”中的 GitHub 链接指向 `QFYNAwn/shizuku-extra`。
- 底部是 **首页 / 终端** 两个按钮；终端已从首页卡片移到底部导航，切换时终端会话保持，页面使用横向滑动过渡。
- 在首页卡片列表或终端内容上左右滑动也可以切换首页和终端；从可滚动列表或终端输出上起手时同样有效。
- 进入 **设置 → 界面外观 → 液态玻璃** 打开效果；首页、终端和底部导航会使用液态玻璃，其他界面保持原样。
- 液态玻璃开启时，顶部标题栏使用半透明主题渐变，背景会透出，不再是实心黑块。
- 修复：使用自定义背景图时，液态玻璃背景改为预模糊缓存并由折射着色器直接绘制，不再在背景视图上使用运行时 RenderEffect；切换终端模式时不再出现局部未模糊矩形块。
- 高斯模糊：在 **设置 → 界面外观** 的“液态玻璃”下方有独立的“高斯模糊”开关（Android 12+；关闭液态玻璃时该开关不可用）。
- 折射效果：在 **设置 → 界面外观** 的“液态玻璃”下方有独立的“折射效果”开关（Android 13+；关闭液态玻璃时该开关不可用）。
- 流光效果：在 **设置 → 界面外观** 的“液态玻璃”下方有独立的“流光效果”开关（默认开启；关闭液态玻璃时该开关不可用）。开启后，液态玻璃表面会缓慢扫过柔和的流光。
- 液态玻璃：去掉卡片底部的灰色覆盖，降低白色填充，背景改用更明亮的极光色并增加实时高斯模糊（Android 12 及以上；旧系统保留颜色和半透明效果）。
- 自定义主题：在 **设置 → 界面外观 → 自定义主题** 开启，或直接点“主题色”选择任意颜色。系统会按所选颜色生成整套 Material 浅色/深色配色；启用后“使用系统主题颜色”会被暂时隐藏并由自定义主题覆盖，关闭自定义主题后会恢复原来的系统主题颜色设置。
- 自定义主题依赖 Android 12+ 的动态颜色能力，旧系统不显示该选项；更改主题色后界面会自动重建以应用新配色。
- 自定义背景图：在 **设置 → 界面外观 → 背景图** 选择任意图片。图片会居中裁切、压缩后保存到应用私有目录；其他页面作为带遮罩的窗口背景，首页开启液态玻璃时图片会在玻璃层中模糊并带主题色遮罩，替代原来的极光色块。背景图会铺满顶部状态栏和标题栏，无论是否开启液态玻璃；可用“移除背景图”删除。
- 背景图不依赖 Android 12；自定义主题色仍需要 Android 12+ 动态取色。
- 终端：普通用户 / ADB / ADB Root / Root 四个模式。通过 root 启动 Shizuku Extra 后默认进入 **ADB Root**（通过服务的 root 身份执行远程命令）；通过 ADB/无线调试启动时默认 ADB；服务未运行时默认普通用户。服务启动或身份变化后，终端会自动跟随新的默认模式（手动选择模式后保持手动选择）。输入 `su` 切换到 Root 模式：优先启动本地 `su`；本地 `su` 不可用且服务以 root 运行时会回退到远程 root shell；没有 root 权限时会提示失败。
- 终端提示符显示当前模式与目录，例如 `adb-root:/sdcard #`；执行 `cd` 后目录会更新。
- 设置 → 终端中的开关可选择让 ADB Root 降为 UID 2000（shell）：开启后 ADB Root 会话以 UID 2000 运行，提示符使用 `$`，右上角显示 `UID 2000`；关闭时仍为 Root 身份。Root 模式始终是 Root，不受该开关影响。
- **Root 启动自动降权**：设置 → 启动中的开关让以 Root 启动的 Shizuku Extra 服务在启动后永久降为 UID 2000（shell）。此时首页状态显示 `ADB Shell`，授权页只允许 ADB 授权；终端仍保持 ADB Root / Root 模式（通过本地 Root 运行），不受该开关影响。切换开关会自动重启服务。
- 终端右上角显示当前 UID（例如 `UID 0`、`UID 2000`）；Root 模式下输入 `exit` 返回进入 Root 前的模式，在 ADB Root 或 ADB 模式下输入 `exit` 返回普通用户模式。
- 终端是逐条命令的命令行控制台，没有完整 TTY，`top`、`vi` 等全屏程序不可用。
- 液态玻璃的模糊作用于流动背景层；卡片、底部导航和终端表面透出模糊后的清透背景。
