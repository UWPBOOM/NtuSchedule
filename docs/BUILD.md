# 构建与测试

项目采用 Kotlin 和 Jetpack Compose。建议安装 JDK 17、Android SDK 37.2 和 Android SDK Build-Tools 37.0.0。Gradle Wrapper 固定为 9.9.4，Android Gradle Plugin 为 9.5.3。

## 本地构建

使用 Android Studio 打开仓库根目录，或配置 `JAVA_HOME` 和 `ANDROID_HOME` 后从根目录执行以下命令。Android Studio 可以生成本机的 `local.properties`。

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assemblePreview :app:assembleRelease
```

Windows 可使用 `gradlew.bat` 或双击 `Build-Schedule.cmd`。脚本优先使用现有环境变量，同时兼容相邻目录中已有的工具链。

| 变体 | 应用标识 | 用途 |
| --- | --- | --- |
| preview | `com.example.ntuschedule.preview` | 使用本机调试证书，启用 R8 和资源压缩，可与正式版并存 |
| release | `com.example.ntuschedule` | 生成未签名正式构建，需另行签名后安装 |
| debug | `com.example.ntuschedule` | 与正式版共用包名，建议在独立测试设备运行 |

预览包位于 `app/build/outputs/apk/preview/app-preview.apk`。正式构建位于 `app/build/outputs/apk/release/app-release-unsigned.apk`。请勿将私钥、签名密码和本地工具链配置提交到仓库。

## 验证

连接独立的 Android 模拟器后执行设备测试。测试包含 UI 操作和本地模拟的教务页面，无需向测试程序提供学校账号。

```sh
./gradlew :app:connectedDebugAndroidTest
```

发布者使用 Android SDK 的 `apksigner` 对构建产物签名。可在 Build-Tools 目录执行以下命令，核对输出中的签名证书 SHA-256 与[首页](../README.md)公布的指纹。

```sh
apksigner verify --verbose --print-certs NTU-Schedule-2.0.5.apk
zipalign -c -P 16 4 NTU-Schedule-2.0.5.apk
```

在 Windows PowerShell 中可用 `Get-FileHash .\NTU-Schedule-2.0.5.apk -Algorithm SHA256` 核对 Release 附件的 SHA-256。证书指纹用于识别签名，文件哈希值用于核对这一份安装包。
