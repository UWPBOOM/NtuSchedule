# NTU 课程表

**本项目全程由 ChatGPT 6.3 Astra 构建。**

NTU 课程表是一款面向南通大学学生的非官方 Android 应用。支持从教务系统导入课表、离线查看日程与周表，并通过 **EasierNTU** 查询考试安排、空闲教室和宿舍剩余电量。

**安装包大小**　3.03 MB（2.3.4 正式版）　·　**系统要求**　Android 8.0 及以上

**[下载 2.3.4 正式版 APK](https://github.com/UWPBOOM/NtuSchedule/releases/download/v2.3.4/NTU-Schedule-2.3.4.apk)**　·　[对应源码](https://github.com/UWPBOOM/NtuSchedule/releases/download/v2.3.4/NTU-Schedule-2.3.4-source.zip)　·　[最新发布](https://github.com/UWPBOOM/NtuSchedule/releases/latest)　·　[使用指南](docs/USAGE.md)　·　[更新日志](CHANGELOG.md)　·　[隐私说明](PRIVACY.md)

如需反馈问题或提出建议，请通过 **QQ 2451177632** 联系开发者。

## 界面与交互

<p align="center">
  <img width="100%" src="docs/preview/schedule.webp" alt="从左至右依次演示日程滑动与日期联动、周表课程展开与中途返回、深色模式下的侧栏和课程详情">
  <br>
  <sub>日程、周表与校园服务侧栏。使用 <a href="https://github.com/UWPBOOM/NtuSchedule/releases/tag/v2.3.4">2.3.4 正式版</a>的示例课表录制，部分动作已放慢。</sub>
</p>

左右滑动日程时，日期高亮随手势移动，课程卡片依次呈现。上课期间，星球插画中的卫星沿轨道移动，位置反映当前课程进度，课间暂停。

[下载竖屏演示（MP4，约 34 秒）](docs/preview/ntu-schedule-2.3.4.mp4?raw=true)　·　[配色与布局设置](docs/USAGE.md#调出自己喜欢的周表)

## EasierNTU 校园服务

点击首页右上角的 **☰**，即可从侧栏进入以下三项服务。

<p align="center">
  <img width="100%" src="docs/preview/campus-services.webp" alt="从左至右依次演示考试倒计时与考场座号、空闲教室查询条件与座位数筛选、宿舍剩余电量与历史读数">
  <br>
  <sub>考试安排 · 空闲教室 · 宿舍电量（使用本地示例数据录制）</sub>
</p>

- **[考试安排](docs/USAGE.md#考试安排与倒计时)**　按学期查询考试时间、考场和座号。下一场考试置顶显示倒计时，同一教务会话内可离线查看已缓存的安排。
- **[空闲教室](docs/USAGE.md#空闲教室)**　按校区、教学周、星期和连续节次查询，可按楼号、教室名称或座位数筛选。实际开放情况以现场为准。
- **[宿舍电量](docs/USAGE.md#宿舍电量)**　查询宿舍剩余电量，查看最近七次读数的变化趋势和历史记录。该功能移植自 [NTU EcoCheck](https://github.com/UWPBOOM/NTU_EcoCheck)。

## 课表功能

| 功能 | 说明 |
| --- | --- |
| 课表管理 | 按学期管理多份课表，分别设置开学日期、作息和调休，支持单双周排课和整周实践 |
| [外观设置](docs/USAGE.md#调出自己喜欢的周表) | 自定义主题色、壁纸、字号和卡片布局，支持深色模式、整周预览和多套预设 |
| [智能更新](docs/USAGE.md#智能更新课表) | 更新前可[核对调课、缺失课程和时间冲突](docs/USAGE.md#核对调课与缺失课程)，更新后保留手动添加的课程、个人修改和配色 |
| [撤销与恢复](docs/USAGE.md#撤销更新与管理忽略记录) | 更新或覆盖后可直接撤销，每份课表在本机保留最近 3 份快照 |
| [分享与备份](docs/USAGE.md#分享与导出) | 导出 JSON 课表备份，支持[跨设备恢复](docs/USAGE.md#在设备之间迁移)。单独分享 APK 时不包含个人课表 |

## 安装与升级

> [!IMPORTANT]
> **已安装 2.0.5 至 2.3.3 正式版的同学可直接覆盖安装**，无需卸载或重新导入课表。从 2.2.0 或更早版本升级时，会清理无法确认归属的旧考试缓存，请在 **☰ → 考试安排** 重新查询。
>
> **从 1.x 升级前，请先保存手动课程、调休和个人设置。** 2.0.5 启用了新签名，无法覆盖安装旧正式版。卸载旧版会清除本机应用数据。请先截图或记录重要内容，再卸载、安装新版并重新导入课表。
>
> **使用 2.x 预览版的同学**可以同时安装正式版。在预览版的「设置 → 课表备份与恢复」逐份导出，再在正式版中打开备份文件。核对完成后再决定是否卸载预览版。

**从 2.2.0 或更早版本升级后第一次更新课表**，无法判断来源的记录默认保留。请在详情里逐条核对，勾选需要替换或移除的旧记录，避免调课后新旧安排同时出现。

## 开始使用

安装 APK 后，可选择 **体验示例课表**。试用无需登录，示例数据不会写入个人课表。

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
