# NTU 课程表

**本项目全程由 ChatGPT 6.3 Astra 构建。**

为南通大学学生设计的非官方 Android 课程表。导入教务课表，离线查看日程和周表，在 **EasierNTU** 侧栏查考试、找空闲教室、看宿舍电量。

**[下载 2.3.4 正式版 APK](https://github.com/UWPBOOM/NtuSchedule/releases/download/v2.3.4/NTU-Schedule-2.3.4.apk)**　·　[对应源码](https://github.com/UWPBOOM/NtuSchedule/releases/download/v2.3.4/NTU-Schedule-2.3.4-source.zip)　·　[最新发布](https://github.com/UWPBOOM/NtuSchedule/releases/latest)　·　[使用指南](docs/USAGE.md)　·　[更新日志](CHANGELOG.md)　·　[隐私说明](PRIVACY.md)

如果遇到 Bug 或有改进建议，欢迎通过 **QQ 2451177632** 向我反馈。

## [2.3.4 正式版](https://github.com/UWPBOOM/NtuSchedule/releases/tag/v2.3.4) · 2026-12-30

**点开周表课程，详情从原卡片平滑展开。** 填色、侧边条和描边都沿用你设置的圆角、底色和透明度。课程名逐渐淡出，描边和侧边条跟着卡片边缘移动。关闭详情时，卡片沿原路收回。

<p align="center">
  <img width="640" src="docs/screenshots/week-card-comparison.gif" alt="四倍慢放对比，左侧旧版点击后闪出色块，右侧新版从高等数学卡片的原有描边和圆角展开">
</p>

可在 **设置 → 课程格子与周表 → 布局** 调整卡片风格。想用淡入淡出切换详情，可在 **设置 → 日程与操作** 打开 **减少动态效果**。[周表设置指南](docs/USAGE.md#调出自己喜欢的周表)

## 课表与应用更新

**重新导入课表，自己加的课也能留下。** 同一学期再次导入时，如果课程安排和开学日期都没变，点 **保留当前课表** 就能回到首页。想用教务课表重置个人修改，也可以点 **覆盖当前课表**，在确认框里打开 **保留手动课程**，再核对总数和新增的时间冲突。

<p align="center">
  <img width="31%" src="docs/screenshots/import-unchanged.png" alt="重复导入时保留当前课表、手动课程和个人修改">
  <img width="31%" src="docs/screenshots/import-keep-manual.png" alt="覆盖前选择保留手动课程并查看记录总数">
  <img width="31%" src="docs/screenshots/import-result.png" alt="覆盖后在首页查看保留的手动课程数量，也可以撤销">
</p>

**查看全部课程** 支持平滑展开和收起。导入结果会显示在首页底部，更新或覆盖后可直接点 **撤销**。[深色模式示例](docs/screenshots/import-result-dark.png) · [导入与覆盖说明](docs/USAGE.md#智能更新课表)

- **[核对课表变化](docs/USAGE.md#核对调课与缺失课程)**　按周处理分段调课，同名课程无法确定对应关系时可手动选择。更新前提示新增的时间冲突，课表数据异常时默认保留缺失课程。
- **[撤销与忽略](docs/USAGE.md#撤销更新与管理忽略记录)**　更新或覆盖后可在首页点 **撤销**。每份课表在本机保留最近 3 份快照，可从 **课表设置 → 更新记录** 恢复。删除教务课程时，可选择本学期不再导入这条记录。
- **[智能更新课表](docs/USAGE.md#智能更新课表)**　同一学期再次导入时，先看新增、调整和取消了哪些课。点 **查看详情** 对比时间、周次、教师和教室，点 **确认更新** 才会保存。手动添加的课、个人修改和配色都会保留。
- **[每天自动检查更新](docs/USAGE.md#每天自动检查更新)**　发现新版应用时，首页会弹出提示。可以点 **取消**，也可以点 **浏览器下载**。默认开启，可在 **设置 → 关于 NTU 课程表** 关闭。应用不会自动安装，也不会自动登录教务系统或改动课表。

<p align="center">
  <img width="31%" src="docs/screenshots/merge.png" alt="课表变化预览，新增、调整、取消各一项，并保留手动课程">
  <img width="31%" src="docs/screenshots/import-protection.png" alt="示例课表仅返回 1 条记录，默认保留缺失的 16 条">
  <img width="31%" src="docs/screenshots/update-history.png" alt="在课表设置中选择最近 3 次快照之一恢复">
</p>

**从 2.2.0 或更早版本升级后第一次更新课表**，无法判断来源的记录默认保留。请在详情里逐条核对，勾选需要替换或移除的旧记录，避免调课后新旧安排同时出现。

## EasierNTU 校园服务

<p align="center">
  <img width="31%" src="docs/screenshots/drawer.png" alt="EasierNTU 校园插画侧栏">
  <img width="31%" src="docs/screenshots/exams.png" alt="考试安排与下一场倒计时，使用示例数据">
  <img width="31%" src="docs/screenshots/room-filter.png" alt="查询空闲教室时选择校区和连续节次">
</p>

打开首页的 **☰**，侧栏会显示今天的日期、当前课表的教学周和学期。校园插画会随应用切换[深色模式](docs/screenshots/drawer-dark.png)。

- **[考试安排与倒计时](docs/USAGE.md#考试安排与倒计时)**　选好学期即可查看全部考试、考场和座号。下一场置顶，按北京时间倒计时。同一教务会话内可离线查看各学期的缓存，不写入课表。
- **[空闲教室](docs/USAGE.md#空闲教室)**　按校区、教学周、星期和节次查询。搜 `jx`、`jx084` 或“报告厅”都可以，支持部分名称和编号，忽略大小写、空格和连字符。可按座位数[筛选查询结果](docs/screenshots/room-results.png)，实际开放以现场为准。
- **[重新登录](docs/USAGE.md#查询时需要重新登录)**　登录过期时，在学校页面点登录并完成验证，应用会沿用刚才的查询条件。

## 安装与升级

> [!IMPORTANT]
> **已安装 2.0.5 至 2.3.3 正式版的同学可直接覆盖安装**，无需卸载或重新导入课表。从 2.2.0 或更早版本升级时，会清理无法确认归属的旧考试缓存，请在 **☰ → 考试安排** 重新查询。
>
> **从 1.x 升级前，请先保存手动课程、调休和个人设置。** 2.0.5 启用了新签名，无法覆盖安装旧正式版。卸载旧版会清除本机应用数据。请先截图或记录重要内容，再卸载、安装新版并重新导入课表。
>
> **使用 2.x 预览版的同学**可以同时安装正式版。在预览版的「设置 → 课表备份与恢复」逐份导出，再在正式版中打开备份文件。核对完成后再决定是否卸载预览版。

<p align="center">
  <img width="31%" src="docs/screenshots/agenda.png" alt="日程中的课程进度与上课地点">
  <img width="31%" src="docs/screenshots/week.png" alt="周表与今日高亮">
  <img width="31%" src="docs/screenshots/layout.png" alt="自定义课程格子的对齐和尺寸">
</p>

## 宿舍电量与分享

- 首页点设置旁的 **☰ → 宿舍电量**，可以选择宿舍、查询剩余电量、查看历史和最近七次读数。移植自 [NTU EcoCheck](https://github.com/UWPBOOM/NTU_EcoCheck)，沿用课程表主题和学校账号设置。
- 点 **分享与导出**，可把本机安装的 APK 发给同学，或将当前课表另存为 JSON。分享 APK 不会附带课表。
- 详见[宿舍电量使用指南](docs/USAGE.md#宿舍电量)和[分享与导出](docs/USAGE.md#分享与导出)。

[宿舍电量截图](docs/screenshots/electricity.png) · [分享与导出截图](docs/screenshots/share.png)

## 开始使用

需要 Android 8.0 或更高版本。下载 Release 附件中的 `.apk` 文件并安装。首次打开可以点 **体验示例课表**，无需登录，示例也不会写入个人课表。

1. 点 **导入课表**，核对学年、学期和第一周的周一。
2. 在学校页面完成统一身份认证和多因子验证。应用会尝试查询所选学期。
3. 若已看到完整的个人课表，可直接点 **读取本页**。核对已排课、实践课和导入目标后保存。

也可以手动添加课程或从教务课表 HTML、JSON 文件导入。手动新增时周次默认留空，可点选、全选或批量选择单双周。

重新导入同一学期的课表时，有变化可点 **查看详情 → 确认更新**，没有变化可点 **保留当前课表**。**覆盖当前课表** 默认替换全部记录，确认前可打开 **保留手动课程**。切换学期时建议新建课表。

在 **设置 → 关于 NTU 课程表** 中点 **检查更新**，可手动检查正式版。默认使用镜像，可在 **更新来源** 中选择其他镜像或 GitHub 官网。发现新版后，点 **前往更新** 用默认浏览器下载。详见[更新说明](docs/USAGE.md#手动检查更新)。

## 按自己的习惯看课表

| 功能 | 可以做什么 |
| --- | --- |
| 日程 | 查看下一节课、教室、教师和上课进度，跨过零点自动换日 |
| 周表 | 自定义格子对齐、宽高、圆角、字体、透明度、显示字段与时间轴 |
| 课表管理 | 为不同课表设置开学日期、作息与调休，处理课程冲突和整周实践 |
| 外观 | 调整配色、深浅模式和壁纸，预览并保存多套布局 |
| 备份 | 导出当前课表，在另一台设备恢复为独立课表 |

[深色模式](docs/screenshots/dark.png) · [自定义周表](docs/screenshots/styled-week.png) · [课程详情](docs/screenshots/detail.png) · [日程样式](docs/screenshots/day-options.png) · [作息时间](docs/screenshots/bells.png)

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
