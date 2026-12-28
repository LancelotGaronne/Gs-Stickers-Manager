# G's Stickers Manager · 小G贴贴

![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)
![License](https://img.shields.io/badge/License-GPL--3.0-blue)

一个本地优先的 Android 贴纸（GIF 表情）管理器：把保存好的表情按表情包整理，通过系统分享发送到微信 / QQ 等聊天软件，并支持 zip 导入导出与悬浮窗快捷取用。

> **状态：0.0.6.2。** 已实现表情包管理、添加 / 导入 / 导出、拖拽 / 批量排序、批量改名、ImageKodec 真 GIF 分享缓存、可配置悬浮窗、设置页与“引入”开源许可页。

## 功能

- **表情包管理**：新建（可填写作者）、重命名、修改作者名、删除、自定义封面、批量导出 / 删除。
- **添加表情**：系统文件选择器多选 GIF / PNG / JPG / WebP，选择目标表情包，未选择时自动归入「未分类」。首页右上角加号包含「添加表情 / 新建表情包」，三点菜单包含「导出 / 导入表情包」；进入表情包后加号直接打开添加表情，三点菜单可直接导出当前表情包。
- **包内管理**：固定 action bar 下的主区域滑动切换、webp 静态预览列表、长按拖拽柄排序、保存按钮、未保存返回提示、批量删除 / 移动到其它表情包。进入多选后的「移动到…」弹窗支持在取消按钮同行的左侧直接「新建表情包」，创建后自动刷新目标列表并返回该弹窗。
- **批量排序 / 批量改名**：表情包三点菜单进入；批量排序按点击顺序编号（1、2、3…，支持三位数），确认后按编号排列、未选中项保持原顺序；批量改名逐项编辑输入框（原名为 placeholder 提示，不预填），留空的项跳过改名，期间禁用长按排序，确认后写回。
- **真 GIF 分享**：GIF 直接发送原文件；PNG / JPG / WebP 等非 GIF 由 ImageKodec 转成真正的 GIF（静图保持原尺寸，动图保留帧，256 色中位切分 + Floyd–Steinberg 抖动），以 `image/gif` 分享；导入与导出始终保留原始格式。转换前会把半透明像素与纯白底合成，避免 GIF 丢弃 alpha 后出现黑边；完全透明像素仍保持透明。
- **zip 导入 / 导出**：导出包目录与 manifest（始终导出原格式文件）；导入支持本应用格式，也兼容普通图片压缩包（用压缩包名建包）。
- **悬浮窗**：控制中心快捷设置磁贴；可配置背景/边框颜色、独立不透明度、收起后透明度的圆形气泡；贴边 5 秒自动收起（保留 20% 可点回），拖出屏幕边界也会触发收起；点击隐藏状态的气泡直接打开表情窗口并同时把气泡滑回可见位置；每次唤出时按设置顺序（随机 / 正序 / 倒序）切换一次 emoji。点击气泡打开普通网格窗口，默认位于气泡所在屏幕象限，长按顶部标题栏可拖动窗口；屏幕旋转后气泡会重新贴到原先所在的侧边。
- **设置页**：颜色统一为「悬浮按钮颜色 / 悬浮按钮边框颜色 / 表情菜单颜色」三组，每组均为 RGB 拾色器（预设配色 + R/G/B 滑条 + 十六进制输入）与独立不透明度滑条，表情菜单颜色保留「同步悬浮按钮颜色」开关；另有收起后不透明度、网格列数、emoji 播放顺序与过滤模式、缓存清空（显示占用大小）、分享目标（自动识别前台应用 / 系统分享 / 微信 / QQ / TIM）；系统分享仅保留 QQ、TIM、微信三个目标。
- **开源许可**：「软件详情 → 关于 → 引用 → 引入」列出 ImageKodec、ArchiveKodec 等项目，点击查看完整 LICENSE / NOTICE 与项目链接；底部可打开自动汇总的全部第三方组件许可（Release 包完整生成）。
- 全部数据保存在应用私有目录，**不申请存储权限**。

## 环境要求

- JDK 21+（本项目本地使用 Android Studio 自带 JBR 25）
- Android SDK Platform 37、Build-Tools 36
- Gradle Wrapper 9.9.3（随工程提供）、AGP 9.5.3、Kotlin / Compose compiler plugin 2.5.0
- ImageKodec Android 0.7.0 需要 Kotlin 2.5.0；当前 AGP 9.5.3 + Gradle 9.9.3 组合已在本地验证可构建

最低运行系统：Android 9（API 28）；targetSdk 37。

## 构建

```bash
# Debug 包
./gradlew assembleDebug

# 单元测试
./gradlew testDebugUnitTest

# Release 包（需配置签名，见下文）
./gradlew assembleRelease
```

Windows 下使用 `gradlew.bat`。

首次构建前，在项目根目录创建 `local.properties`（已忽略，不会提交）：

```properties
sdk.dir=C\:\\Users\\<用户名>\\AppData\\Local\\Android\\Sdk
```

## 使用

1. 打开应用，在「表情管理」固定 action bar 右上角：`+` 中添加表情或新建表情包，`⋮` 中导出或导入表情包；点击表情包后主区域从右侧滑入，顶部返回箭头回到列表，action bar 保持不动。
2. 新建表情包可填写作者名；长按表情包或点击进入后 action bar 的三点菜单可重命名、修改作者名、设置封面、删除以及直接导出当前表情包。
3. 进入表情包：点击表情预览并分享（非 GIF 会在首次需要时转成 GIF 缓存）；长按拖拽柄排序；右下角磁盘按钮保存；长按表情可多选并批量删除 / 移动（移动到弹窗左下角可直接新建表情包）；右上角 `+` 直接打开添加表情；三点菜单提供「批量排序」「批量改名」与「导出表情包」。
4. 导出：首页 `⋮ → 导出表情包` 勾选表情包后保存 zip；表情包内 `⋮ → 导出表情包` 直接导出当前表情包。
5. 导入：首页 `⋮ → 导入表情包`，选择本应用导出的 zip 或普通图片 zip。
6. 悬浮窗：在系统控制中心编辑磁贴，添加「小G贴贴」；首次使用按提示授予「显示在其他应用上层」权限。气泡配色/不透明度/轮播顺序/emoji 均在「软件详情」设置页调整。点击气泡或隐藏后的边缘残留部分直接打开表情包网格；长按窗口顶部标题栏可拖动窗口；将气泡拖出屏幕边界即收起；贴边 5 秒后自动收起。

## 数据存储

```
files/
├── databases/gstickers.db      # 表情包索引（id、名称、作者、封面、时间）
└── packs/<packId>/
    ├── manifest.json           # 名称、作者、封面、表情 hash ↔ 原名对照表
    └── <stickerHash>.<ext>     # 原始表情文件，按内容哈希命名

cache/temp/
└── sticker-v3/
    ├── thumb/<hash>.webp       # ImageKodec 静态预览缓存（最长边 320px、质量 82，仅预览）
    └── share/<hash>.gif        # 非 GIF 经 ImageKodec 转成的真实 GIF（仅分享）
```

- `packId` / `stickerHash` 均为 16 位十六进制；后者取文件 SHA-256 前 8 字节，用于去重与缓存命名。
- manifest 是表情包内容的唯一事实来源，数据库启动时会根据磁盘重建。
- 缓存丢失会在启动、添加 / 导入或下次分享时自动重建；启动会清理其他 `sticker-v*` 代际目录以及旧版临时缓存目录。

## 快捷设置磁贴

`OverlayTileService` 提供系统控制中心开关；`OverlayService` 以前台服务维持气泡。关闭应用界面后气泡仍然可用，通知栏常驻通知可随时关闭悬浮窗。

## 设置

「软件详情」tab 同时承载设置（无 action bar）：

| 设置 | 说明 |
| --- | --- |
| 悬浮按钮颜色 / 悬浮按钮边框颜色 / 表情菜单颜色 | 每组包含 RGB 颜色（预设配色、R/G/B 滑条、十六进制输入）与独立不透明度滑条，默认黑色按钮 100%、边框 0%、表情菜单跟随按钮 |
| 同步悬浮按钮颜色 | 表情菜单颜色第一项；开启时表情菜单与悬浮按钮同色同透明度，关闭后可独立设置 RGB 与不透明度 |
| 收起后不透明度 | 默认 50%，气泡收起贴边后的整体透明度 |
| 表情网格列数 | 默认 2，可在 2–6 之间调整 |
| 缓存 | 显示当前缓存占用大小，点击「清空缓存」确认后删除预览 / 分享缓存并提示；建议重启应用以重建缓存 |
| 分享目标 | 自动识别 / 系统分享 / 微信 / QQ / TIM。自动识别通过「使用情况访问」判断当前前台应用，若为 QQ / TIM / 微信则用 `ACTION_SEND + setPackage` 直接打开其分享入口，否则回退系统分享；系统分享通过 `EXTRA_EXCLUDE_COMPONENTS` 只保留 QQ、TIM、微信三个目标（未安装时提示无法分享） |
| 使用情况访问权限 | 仅在选择「自动识别」时出现，点击「去授权」跳转系统设置；授权状态在返回页面时自动刷新 |
| Emoji 轮播 | 播放顺序：随机（默认）/ 正序 / 倒序；模式：全部 / 白名单 / 黑名单；支持输入自定义 emoji，留空时轮播全部 |

## 权限

| 权限 | 用途 |
| --- | --- |
| `SYSTEM_ALERT_WINDOW` | 显示悬浮气泡与表情窗口 |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | 维持悬浮窗服务 |
| `POST_NOTIFICATIONS` | 悬浮窗前台服务通知（Android 13+） |
| `PACKAGE_USAGE_STATS` | 可选：自动识别前台应用（使用情况访问，需用户在系统设置中手动授权） |

文件选择与保存全部使用 SAF，不申请存储权限。

## 已知限制

- 非 GIF 分享会转成真正的 GIF；GIF 只有 256 色与 1-bit 透明，无法无损还原真彩色 PNG / JPG，转换使用原尺寸、中位切分与 Floyd–Steinberg 抖动尽量还原。半透明像素在分享 GIF 中会与纯白底合成并变为不透明（仅 `alpha=0` 保持透明），WebP 预览不做该合成。
- webp 预览缓存保持 320px、质量 82 的有损压缩，只影响缩略图显示，不影响分享缓存与原始文件。ImageKodec 为纯 Kotlin 编解码，大图转换较慢且占内存，因此限制了输入文件大小、总像素与动画帧数。
- 开源许可自动汇总页在 Debug 包中只显示占位条目，Release 包才生成完整列表；部分 AndroidX 依赖的 POM 只提供许可链接而非全文，重点项目的全文与 NOTICE 在“引入”页展示。
- 悬浮窗表情包较大时网格窗口需要滚动查看。
- 系统分享通过排除组件的方式只保留 QQ、TIM、微信；如果三者都未安装会提示无法分享。
- 自动识别前台应用依赖系统「使用情况访问」特殊权限；未授权时自动回退系统分享。部分 Android 14 设备上 UsageStats 事件可能不准确，此时也会回退系统分享。Android 不提供普通权限读取前台应用，也无法自动定位到具体聊天窗口。

## 自动发布

推送 `v*` 形式的标签会触发 GitHub Actions：构建 APK 并自动创建对应的 GitHub Release。

```bash
git tag v0.0.1
git push origin v0.0.1
```

工作流同时会在 `main` 分支的 push / PR 上执行 Debug 构建检查。

### Release 签名配置

未配置签名时，Release 工作流会退回构建 Debug 包。要发布正式签名包，请在仓库 **Settings → Secrets and variables → Actions** 中添加：

| Secret | 说明 |
| --- | --- |
| `KEYSTORE_BASE64` | 签名密钥库文件的 Base64 编码 |
| `KEYSTORE_PASSWORD` | 密钥库密码 |
| `KEY_ALIAS` | 密钥别名 |
| `KEY_PASSWORD` | 密钥密码 |

应用模块会读取 `KEYSTORE_PATH` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD` 环境变量完成签名。

生成 Base64 编码（Git Bash）：

```bash
base64 -w 0 release.keystore
```

## 目录结构

```
.
├── .github/workflows/        # CI / Release 工作流
├── app/                      # Android 应用模块
│   └── src/main/
│       ├── assets/licenses/  # 开源项目目录与 LICENSE / NOTICE 原文
│       └── java/person/lancelotgaronne/gstickers/
│           ├── data/         # 仓库、manifest、SQLite、zip、ImageKodec 缓存、批量逻辑
│           ├── ui/           # Compose 界面、对话框与开源许可页面
│           ├── overlay/      # 磁贴、前台服务、气泡、网格窗口
│           └── viewmodel/
├── docs/设计方案.md           # 设计与取舍说明
├── gradle/libs.versions.toml
├── build.gradle.kts
├── README/
│   └── images/
├── LICENSE
└── README.md
```

## 许可证

本项目基于 [GNU General Public License v3.0](LICENSE) 开源。
