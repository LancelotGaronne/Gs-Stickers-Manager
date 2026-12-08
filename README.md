# G's Stickers Manager · 小G贴贴

![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)
![License](https://img.shields.io/badge/License-GPL--3.0-blue)

一个本地优先的 Android 贴纸（GIF 表情）管理器：把保存好的表情按表情包整理，通过系统分享发送到微信 / QQ 等聊天软件，并支持 zip 导入导出与悬浮窗快捷取用。

> **状态：0.0.1 初版。** 已实现表情包管理、添加 / 导入 / 导出、拖拽排序、统一 GIF 分享与悬浮窗；后续版本将补充软件详情与设置项。

## 功能

- **表情包管理**：新建、重命名、删除、自定义封面、批量导出 / 删除。
- **添加表情**：系统文件选择器多选 GIF / PNG / JPG / WebP，选择目标表情包，未选择时自动归入「未分类」。
- **包内管理**：静态预览列表、长按拖拽柄排序、保存按钮、未保存返回提示、批量删除 / 移动到其它表情包。
- **统一 GIF 分享**：GIF 原样发送；PNG / JPG / 静态 WebP 通过内置编码器转成单帧 GIF（256 色 + 透明索引），以 `image/gif` 分享。
- **zip 导入 / 导出**：导出包目录与 manifest；导入支持本应用格式，也兼容普通图片压缩包（用压缩包名建包）。
- **悬浮窗**：控制中心快捷设置磁贴开关、贴边半透明 emoji 气泡、拖动吸附、径向旋转菜单、按表情包取用表情并分享。
- 全部数据保存在应用私有目录，**不申请存储权限**。

## 环境要求

- JDK 21+（本项目本地使用 Android Studio 自带 JBR 25）
- Android SDK Platform 37、Build-Tools 36
- Gradle Wrapper 9.9.3（随工程提供）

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

1. 打开应用，在「表情管理」右上角 `+` 中添加表情或新建表情包。
2. 点击表情包进入详情：点击表情预览并分享；长按拖拽柄排序；右下角磁盘按钮保存；长按表情可多选并批量删除 / 移动。
3. 导出：`+ → 导出表情包`，勾选表情包后保存 zip。
4. 导入：`+ → 导入表情包`，选择本应用导出的 zip 或普通图片 zip。
5. 悬浮窗：在系统控制中心编辑磁贴，添加「小G贴贴」；首次使用按提示授予「显示在其他应用上层」权限。点击气泡展开菜单，拖动旋转，点击表情包切换为表情，点击表情即可分享。贴边隐藏后点击可恢复并刷新 emoji。

## 数据存储

```
files/
├── databases/gstickers.db      # 表情包索引（id、名称、作者、封面、时间）
└── packs/<packId>/
    ├── manifest.json           # 名称、作者、封面、表情 hash ↔ 原名对照表
    └── <stickerHash>.<ext>     # 原始表情文件，按内容哈希命名

cache/temp/
├── thumb/v1/<hash>.webp        # 静态预览缓存
├── anim/v1/<hash>.gif          # 低质量动画缓存（悬浮窗使用）
└── share/v1/<hash>.gif         # 静态图分享用单帧 GIF
```

- `packId` / `stickerHash` 均为 16 位十六进制；后者取文件 SHA-256 前 8 字节，用于去重与缓存命名。
- manifest 是表情包内容的唯一事实来源，数据库启动时会根据磁盘重建。
- 缓存丢失会在启动或下次访问时自动重建。

## 快捷设置磁贴

`OverlayTileService` 提供系统控制中心开关；`OverlayService` 以前台服务维持气泡。关闭应用界面后气泡仍然可用，通知栏常驻通知可随时关闭悬浮窗。

## 权限

| 权限 | 用途 |
| --- | --- |
| `SYSTEM_ALERT_WINDOW` | 显示悬浮气泡与径向菜单 |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | 维持悬浮窗服务 |
| `POST_NOTIFICATIONS` | 悬浮窗前台服务通知（Android 13+） |

文件选择与保存全部使用 SAF，不申请存储权限。

## 已知限制

- 动画 WebP / APNG 暂不能转 GIF，会提示不支持。
- 静态图转 GIF 为 256 色（GIF 格式限制），照片类图片会有一定色带。
- 悬浮窗径向菜单在表情包较大时只绘制屏幕内可见弧段，需要拖动旋转查看其它项。
- 软件详情 tab 目前为占位内容。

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
│   └── src/main/java/person/lancelotgaronne/gstickers/
│       ├── data/             # 仓库、manifest、SQLite、zip、缓存、GIF 编码器
│       ├── ui/               # Compose 界面与对话框
│       ├── overlay/          # 磁贴、前台服务、气泡、径向菜单
│       └── viewmodel/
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
