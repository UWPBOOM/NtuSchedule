# 构建与测试

项目采用 Kotlin 和 Jetpack Compose。建议安装 JDK 17、Android SDK 37.2 和 Android SDK Build-Tools 37.0.0。Gradle Wrapper 固定为 9.9.4，Android Gradle Plugin 为 9.5.3。

## 本地构建

当前源码对应 **[2.3.4 正式版](https://github.com/UWPBOOM/NtuSchedule/releases/tag/v2.3.4)**（`versionCode = 20`）。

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

## 随包许可与源码

所有构建都会把根目录的 [LICENSE](../LICENSE) 打包为 `assets/LICENSE`，可在 **设置 → 关于 NTU 课程表 → 开源许可证** 离线查看。

通过 GitHub Releases 分发 APK 时，请在下载链接旁提供对应版本的完整源码和构建脚本，供接收者免费下载。若使用 GitHub 自动生成的源码压缩包，请确认发布标签指向构建 APK 的同一份源码，且没有遗漏本地改动。详见 [GPLv3 第 6 条](../LICENSE#L245)。

## 发布更新

应用在首页所在的活动启动时注册系统周期任务，要求联网并保留到设备重启后。前台和后台共用 DataStore 内按本地日期记录的自动检查次数。手动检查不受该次数限制。DailyUpdatesTest 模拟并发检查、跨日、取消后再次进入、断网、换源和异常响应。测试弹窗使用模拟版本号，不会导航到实际下载链接。

自动和手动更新检查使用 GitHub 最新正式版。发布时请使用 `v主版本.次版本.修订号` 标签（如 `v2.3.4`），与 `versionName` 一致，递增 `versionCode`。上传签名正式包 `NTU-Schedule-2.3.4.apk`、对应源码 `NTU-Schedule-2.3.4-source.zip` 和 `SHA256SUMS.txt`，文件名中的版本号随版本替换。

GitHub 官网及两个支持 API 的镜像使用 [Releases 最新正式版接口](https://docs.github.com/en/rest/releases/releases#get-the-latest-release)。`ghproxy.net` 使用[最新发布附件](https://docs.github.com/en/repositories/releasing-projects-on-github/linking-to-releases)，从 `SHA256SUMS.txt` 读取正式版文件名。每行依次为 64 位十六进制 SHA-256、两个空格和文件名。请确保只有一条正式版 APK 记录，其他行可以列出源码包、预览版等文件。

从 2.3.1 起，自动弹窗和手动检查共用更新日志。从 2.3.2 起，两种检查方式均使用底部面板。请把主要变化写在 GitHub Release 正文开头。应用从同一次 API 响应的 `body` 提取纯文本，默认预览前 5 行、最多 200 个字符，展开后最多显示 3000 个字符。正文链接不用于导航。来源只提供校验文件或没有可显示的正文时，可通过版本号打开对应标签的 GitHub 发布页。

## 验证

- `MotionTest` 对比周表卡片打开详情前、动画开始时和关闭后的像素，覆盖三种卡片风格、展开中途返回、滚动后部分可见的冲突课程，以及减少动态效果。
- `ScheduleMergeRegressionTest` 组合 15 个调课分界点与 16 个个人取消周次，验证 240 种分段调课、重复导入和重新合并的结果。另有同名课程和缺失周次测试。
- `ScheduleReviewTest`、`ImportReviewTest` 和 `ImportReviewDeviceTest` 覆盖异常减少、忽略范围、冲突预览和导入核对。
- `ImportFlowDeviceTest` 验证同学期重复导入、全部忽略、选择保留手动课、覆盖前的冲突预览和首页撤销。
- `StabilityDeviceTest`、`SmartUpdateDeviceTest` 和 `ScheduleHistoryDeviceTest` 覆盖 Room 数据库从版本 2 逐步升级到版本 5、事务回滚、快照恢复、跨学年导入、旧记录选择、会话切换、滑块写入次数以及每天检查的系统任务。
- `ReleaseNotesTest` 和 `ReleaseNotesDeviceTest` 使用模拟发布信息，验证日志提取、展开与收起、无日志时的发布页链接、面板位置、滚动时的固定按钮和下滑关闭。

连接独立的 Android 模拟器后执行设备测试。首次运行需要联网获取 Android 测试平台依赖。测试包含 UI 操作和本地模拟的教务页面，无需向测试程序提供学校账号。

```sh
./gradlew :app:connectedDebugAndroidTest
```

发布者使用 Android SDK 的 `apksigner` 对构建产物签名。可在 Build-Tools 目录执行以下命令，核对输出中的签名证书 SHA-256 与[首页](../README.md)公布的指纹。

```sh
apksigner verify --verbose --print-certs NTU-Schedule-2.3.4.apk
zipalign -c -P 16 4 NTU-Schedule-2.3.4.apk
```

在 Windows PowerShell 中可用 `Get-FileHash .\NTU-Schedule-2.3.4.apk -Algorithm SHA256` 核对 Release 附件的 SHA-256。证书指纹用于识别签名，文件哈希值用于核对这一份安装包。
