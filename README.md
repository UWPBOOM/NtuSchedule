# NTU 课程表

**本项目全程由 ChatGPT 6.3 Astra 构建。**

为南通大学学生设计的非官方 Android 课程表。导入教务课表，离线查看日程和周表，在 **EasierNTU** 侧栏查考试、找空闲教室、看宿舍电量。

**[下载 2.3.4 正式版 APK](https://github.com/UWPBOOM/NtuSchedule/releases/download/v2.3.4/NTU-Schedule-2.3.4.apk)**　·　[对应源码](https://github.com/UWPBOOM/NtuSchedule/releases/download/v2.3.4/NTU-Schedule-2.3.4-source.zip)　·　[最新发布](https://github.com/UWPBOOM/NtuSchedule/releases/latest)　·　[使用指南](docs/USAGE.md)　·　[更新日志](CHANGELOG.md)　·　[隐私说明](PRIVACY.md)

如果遇到 Bug 或有改进建议，欢迎通过 **QQ 2451177632** 向我反馈。

## 约 3 MB 的 APK，装下课表和校园服务

出门前看一眼 **日程**，就知道下节课几点开始、在哪间教室。上课后，倒计时会切换为课程进度。想连着自习两节课，先在 **周表** 找个空档，再点 **☰ → 空闲教室** 按时段查询。

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/dark.png">
    <img width="32%" src="docs/screenshots/agenda.png" alt="日程顶部显示正在上的课、教室和进度，下方按时间列出当天课程">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/dark-week.png">
    <img width="32%" src="docs/screenshots/week.png" alt="周表用不同颜色区分课程，高亮今天并标出当前时间">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/drawer-dark.png">
    <img width="31%" src="docs/screenshots/drawer.png" alt="EasierNTU 侧栏的校园插画和考试安排、空闲教室、宿舍电量入口">
  </picture>
</p>

**[配色与布局](docs/USAGE.md#调出自己喜欢的周表)**　喜欢清爽的周表，可以只留课程简称和教室号，用[彩色侧边条](docs/screenshots/styled-week.png)区分课程。也可以换成填色或描边，搭配自己的壁纸。调好字号、间距和圆角后，还能保存多套布局。切到深色模式，侧栏的校园插画也会换成[夜景](docs/screenshots/drawer-dark.png)。

**流畅的卡片动效**　轻点一门课，详情沿着卡片原有的圆角和描边展开。中途按返回，卡片也会从当前位置平滑收回。想改用淡入淡出，可以打开 **设置 → 日程与操作 → 减少动态效果**。

<p align="center">
  <img width="480" src="docs/screenshots/week-card-comparison.gif" alt="四倍慢放对比，左侧旧版点击时闪出色块，右侧新版从高等数学卡片的原有描边和圆角展开">
  <br>
  <sub>周表卡片展开对比 · 四倍慢放 · 右侧为 <a href="https://github.com/UWPBOOM/NtuSchedule/releases/tag/v2.3.4">2.3.4 正式版</a>（2026-12-30）</sub>
</p>

## 常用功能

| 功能 | 可以做什么 |
| --- | --- |
| 多份课表 | 分学期管理课程，单独设置开学日期、作息和调休，支持单双周和整周实践 |
| [智能更新](docs/USAGE.md#智能更新课表) | 先[核对调课、缺失课程和时间冲突](docs/USAGE.md#核对调课与缺失课程)，确认后再更新，保留手动课程、个人修改和配色 |
| [撤销与恢复](docs/USAGE.md#撤销更新与管理忽略记录) | 更新或覆盖后可直接撤销，每份课表在本机保留最近 3 份快照 |
| [考试安排](docs/USAGE.md#考试安排与倒计时) | 查看各科考场和座号，下一场考试置顶倒计时。同一教务会话内可离线查看缓存 |
| [空闲教室](docs/USAGE.md#空闲教室) | 按校区和连续节次查询，再按楼号、教室名或座位数筛选，实际开放以现场为准 |
| [宿舍电量](docs/USAGE.md#宿舍电量) | 查剩余电量、最近七次读数和历史记录，功能移植自 [NTU EcoCheck](https://github.com/UWPBOOM/NTU_EcoCheck) |
| [分享与备份](docs/USAGE.md#分享与导出) | 导出 JSON 课表备份用于[换机恢复](docs/USAGE.md#在设备之间迁移)，也可单独分享 APK，安装包不含个人课表 |

## 安装与升级

> [!IMPORTANT]
> **已安装 2.0.5 至 2.3.3 正式版的同学可直接覆盖安装**，无需卸载或重新导入课表。从 2.2.0 或更早版本升级时，会清理无法确认归属的旧考试缓存，请在 **☰ → 考试安排** 重新查询。
>
> **从 1.x 升级前，请先保存手动课程、调休和个人设置。** 2.0.5 启用了新签名，无法覆盖安装旧正式版。卸载旧版会清除本机应用数据。请先截图或记录重要内容，再卸载、安装新版并重新导入课表。
>
> **使用 2.x 预览版的同学**可以同时安装正式版。在预览版的「设置 → 课表备份与恢复」逐份导出，再在正式版中打开备份文件。核对完成后再决定是否卸载预览版。

**从 2.2.0 或更早版本升级后第一次更新课表**，无法判断来源的记录默认保留。请在详情里逐条核对，勾选需要替换或移除的旧记录，避免调课后新旧安排同时出现。

## 开始使用

需要 **Android 8.0 或更高版本**。安装 APK 后，点 **体验示例课表** 就能试用，无需登录，也不会写入个人课表。

1. 点 **导入课表**，核对学年、学期和第一周的周一。
2. 在学校页面完成统一身份认证和多因子验证。应用会尝试查询所选学期。
3. 若已看到完整的个人课表，可直接点 **读取本页**。核对已排课、实践课和导入目标后保存。

也可以手动添加课程，或从教务课表 HTML、JSON 文件导入。[查看导入指南](docs/USAGE.md#从教务系统导入)

重新导入同一学期的课表时，有变化可点 **查看详情 → 确认更新**，没有变化可点 **保留当前课表**。**覆盖当前课表** 默认替换全部记录，确认前可打开 **保留手动课程**。切换学期时建议新建课表。

应用默认[每天检查新版本](docs/USAGE.md#每天自动检查更新)，不会自动下载安装包、登录教务系统或改动课表。在 **设置 → 关于 NTU 课程表** 可关闭自动检查、[手动检查更新](docs/USAGE.md#手动检查更新)，或将更新来源从默认镜像切换到 GitHub 官网。

## 下载校验与开发

- 安装包为 `NTU-Schedule-2.3.4.apk`，正式包名为 `com.example.ntuschedule`。可使用 [SHA256SUMS.txt](https://github.com/UWPBOOM/NtuSchedule/releases/download/v2.3.4/SHA256SUMS.txt) 核对下载文件。
- 从 2.0.5 起，正式签名证书的 SHA-256 指纹为 `6cc000cae6f1f49dc9673ae678c94a35a81d374454c821be7b74c72f808cb61a`。
- [构建和测试](docs/BUILD.md) · [反馈问题](https://github.com/UWPBOOM/NtuSchedule/issues/new) · [原始示例课表](docs/test-timetable.json) · [调整后的示例课表](docs/test-timetable-updated.json)

本项目由个人维护，与学校官方应用相互独立。反馈导入问题时请提供版本、卡住的步骤和已脱敏的提示，切勿公开学号、凭据、验证码、会话信息或完整课表。

## 许可证

© 2026 UWPBOOM。NTU 课程表采用 [GNU 通用公共许可证第 3 版](LICENSE)（仅限第 3 版，`GPL-3.0-only`）。第三方组件沿用各自的许可证。

允许使用、修改和商业分发。分发修改版时须标明改动和日期，并按 GPLv3 授权。分发 APK 时须按许可证要求向接收者提供对应的完整源码。

## 2.0 重写手记

距离上一次更新已经过去半年。很感慨不到半年的时间里，AI Agent发展如此壮大，如此迅猛。这次重写了整个应用，重新设计了界面和交互动效，优化了运行性能，也补上了不少实用功能。

## 致谢

使用 Kotlin、Jetpack Compose 和 [Material 3 Expressive](https://developer.android.com/jetpack/androidx/releases/compose-material3) 构建。自定义选项参考[拾光课程表](https://github.com/ShiGuangSchedule/shiguangschedule)，教务字段适配参考[南通大学课表规则](https://github.com/ShiGuangSchedule/shiguang_warehouse/blob/main/resources/NTU/ntu.js)。
