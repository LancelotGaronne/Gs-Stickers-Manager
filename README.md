# G's Stickers Manager

![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)
![License](https://img.shields.io/badge/License-GPL--3.0-blue)

一个用于在 Android 设备上整理、浏览和使用贴纸（GIF）的贴纸管理器。

> **状态：项目初始化中。** 应用代码与功能说明将随开发进度更新；当前仓库已完成 Git、许可证与 CI 基础配置。

## 下载

前往 [Releases](../../releases) 页面下载最新 APK。

## 构建

### 环境要求

- JDK 17
- Android SDK（Android Studio 最新稳定版）
- Gradle Wrapper 随工程提供，无需单独安装

### 本地构建

```bash
# Debug 包
./gradlew assembleDebug

# Release 包（需配置签名，见下文）
./gradlew assembleRelease
```

Windows 下使用 `gradlew.bat`。

首次构建前，在项目根目录创建 `local.properties` 并写入 SDK 路径（该文件已被忽略，不会提交）：

```properties
sdk.dir=C\:\\Users\\<用户名>\\AppData\\Local\\Android\\Sdk
```

## 自动发布

推送 `v*` 形式的标签会触发 GitHub Actions：构建 APK 并自动创建对应的 GitHub Release。

```bash
git tag v1.0.0
git push origin v1.0.0
```

工作流同时会在 `main` 分支的 push / PR 上执行 Debug 构建检查。日常提交也可以使用 GitHub Desktop：登录后通过 `File → Add local repository` 添加本目录即可。

### Release 签名配置

未配置签名时，Release 工作流会退回构建 Debug 包。要发布正式签名包，请在仓库 **Settings → Secrets and variables → Actions** 中添加：

| Secret | 说明 |
| --- | --- |
| `KEYSTORE_BASE64` | 签名密钥库文件的 Base64 编码 |
| `KEYSTORE_PASSWORD` | 密钥库密码 |
| `KEY_ALIAS` | 密钥别名 |
| `KEY_PASSWORD` | 密钥密码 |

应用模块的构建脚本需读取对应环境变量（工作流会设置 `KEYSTORE_PATH`），例如：

```kotlin
signingConfigs {
    create("release") {
        storeFile = file(System.getenv("KEYSTORE_PATH"))
        storePassword = System.getenv("KEYSTORE_PASSWORD")
        keyAlias = System.getenv("KEY_ALIAS")
        keyPassword = System.getenv("KEY_PASSWORD")
    }
}
```

生成 Base64 编码（Git Bash）：

```bash
base64 -w 0 release.keystore
```

## 目录结构

```
.
├── .github/workflows/   # CI / Release 工作流
├── app/                 # Android 应用模块（待添加）
├── build.gradle.kts     # 根构建脚本（待添加）
├── README/              # README 配图与其他语言版本
│   └── images/
├── .gitignore
├── .gitattributes
├── LICENSE
└── README.md
```

## 许可证

本项目基于 [GNU General Public License v3.0](LICENSE) 开源。
