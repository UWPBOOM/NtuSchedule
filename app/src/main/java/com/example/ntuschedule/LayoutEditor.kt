package com.example.ntuschedule

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.time.LocalDate
import java.time.LocalDateTime

private val layoutSaver = Saver<GridLayout, String>(save = { it.encode() }, restore = { GridLayout.read(it) })
private val templates = listOf("默认" to GridLayout(), "紧凑" to GridLayout.compact,
    "舒展" to GridLayout.clear, "描边" to GridLayout.outline)

@Composable
fun LayoutEditor(profileId: String?, back: () -> Unit) {
    val repo = LocalRepo.current
    val data = LocalSchedule.current
    val profile = data.profiles.find { it.id == profileId }
    val original = profile?.let { data.layoutFor(it.id) } ?: data.layout
    var style by rememberSaveable(stateSaver = layoutSaver) { mutableStateOf(original) }
    var library by rememberSaveable { mutableStateOf(data.presets.encode()) }
    val presets = remember(library) { LayoutPresets.read(library) }
    var presetPanel by rememberSaveable { mutableStateOf<PresetPanel?>(null) }
    var full by rememberSaveable { mutableStateOf(false) }
    val base = remember(profileId, data) {
        if (profileId == null || profileId == data.current.id) data else data.preview(profileId, original)
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val motion = MaterialTheme.motionScheme
    val vibrate = LocalHapticFeedback.current
    fun exit() {
        if (style == original && presets == data.presets) back() else confirm = true
    }
    fun save(follow: Boolean = false) {
        val draft = style
        val updated = library
        repo.edit { prefs ->
            if (profileId == null) prefs[Prefs.layout] = draft.encode()
            else if (follow) prefs.remove(Prefs.layoutFor(profileId))
            else prefs[Prefs.layoutFor(profileId)] = draft.encode()
            prefs[Prefs.presets] = updated
            prefs.remove(Prefs.favorite)
        }
        if (data.options.haptic) vibrate.performHapticFeedback(HapticFeedbackType.Confirm)
        back()
    }
    val origin = remember { PreviewOrigin() }
    val dirty = style != original || presets != data.presets
    Scaffold(modifier = Modifier.editorBack(full, dirty) { confirm = true }, topBar = {
        TopAppBar(
            title = { Text(if (profile == null) "课程格子与周表" else "独立格子样式",
                fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = { exit() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回")
                }
            },
            actions = {
                IconButton(onClick = { full = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Visibility, "整周预览")
                }
                Box {
                    IconButton(onClick = { more = true }) { Icon(Icons.Rounded.MoreVert, "样式选项") }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                        DropdownMenuItem(text = { Text("另存为预设") }, leadingIcon = { Icon(Icons.Rounded.BookmarkAdd, null) },
                            onClick = { presetPanel = PresetPanel.NEW; more = false })
                        DropdownMenuItem(text = { Text("管理预设") },
                            leadingIcon = { Icon(Icons.Rounded.Bookmarks, null) },
                            onClick = { presetPanel = PresetPanel.LIST; more = false })
                        DropdownMenuItem(text = { Text("撤销本次修改") }, leadingIcon = { Icon(Icons.Rounded.History, null) },
                            onClick = { style = original; library = data.presets.encode(); more = false })
                        DropdownMenuItem(text = { Text("恢复默认样式") }, leadingIcon = { Icon(Icons.Rounded.RestartAlt, null) },
                            onClick = { style = GridLayout(); more = false })
                        if (profileId != null) DropdownMenuItem(text = { Text("恢复跟随全局") },
                            onClick = { more = false; save(true) })
                    }
                }
                Button(onClick = { save() }, shapes = ButtonDefaults.shapes(), contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier.padding(end = 10.dp)) { Text("完成") }
            }
        )
    }) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val previewHeight = (maxHeight * .30f).coerceIn(115.dp, 248.dp)
            val landscape = maxWidth >= 670.dp || maxHeight < 390.dp && maxWidth > 510.dp
            val preview: @Composable (Modifier) -> Unit = { modifier ->
                CompositionLocalProvider(LocalSchedule provides base) {
                    LayoutPreview(style, modifier.previewOrigin(origin).clickable(onClickLabel = "打开整周预览") { full = true })
                }
            }
            val controls: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier.padding(horizontal = 16.dp)) {
                    ChoiceRow(listOf("布局", "文字", "周表"), tab) { tab = it }
                    AnimatedContent(tab, modifier = Modifier.weight(1f).fillMaxWidth(), transitionSpec = {
                        val d = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(motion.defaultSpatialSpec()) { it / 9 * d } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                            (slideOutHorizontally(motion.fastSpatialSpec()) { -it / 9 * d } + fadeOut(motion.fastEffectsSpec()))
                    }) { page ->
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 10.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            when (page) {
                                0 -> GeometryOptions(style, presets, { presetPanel = PresetPanel.LIST }) { style = it }
                                1 -> GridTextOptions(style) { style = it }
                                else -> WeekOptions(style) { style = it }
                            }
                            if (profile != null) {
                                Hint("仅应用于「${profile.name}」", Modifier.padding(12.dp))
                                TextButton(onClick = { save(true) }) { Text("恢复跟随全局") }
                            } else if (data.layoutFor(data.current.id) != null) {
                                Hint("「${data.current.name}」设置了独立样式，恢复跟随全局后才会使用这里的配置。", Modifier.padding(12.dp))
                            }
                        }
                    }
                }
            }
            if (landscape) Row(Modifier.fillMaxSize()) {
                preview(Modifier.weight(1f).fillMaxHeight())
                controls(Modifier.weight(1f).fillMaxHeight())
            } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                preview(Modifier.fillMaxWidth().height(previewHeight))
                controls(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth())
            }
        }
    }
    EditorPreview(full, origin, { full = false }) {
        val draft = remember(base, style) { base.preview(base.current.id, style) }
        CompositionLocalProvider(LocalSchedule provides draft) {
            FullSchedulePreview(grid = true) { full = false }
        }
    }
    presetPanel?.let { panel ->
        PresetManager(panel, presets, style, { presetPanel = null }, { library = it.encode() },
            { style = it; presetPanel = null })
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("保存样式修改？") },
        text = { Text("保存后会应用到" + if (profile == null) "所有跟随全局的课表。" else "「${profile.name}」。") },
        confirmButton = { TextButton(onClick = { save() }) { Text("保存") } },
        dismissButton = { TextButton(onClick = back) { Text("放弃修改") } })
}

@Composable
private fun LayoutPreview(style: GridLayout, modifier: Modifier) {
    val data = LocalSchedule.current
    val today = remember { LocalDate.now().monday().plusDays(2) }
    val now = remember(data.bells) { LocalDateTime.of(today, data.bells.period(today, 1).start) }
    val calendar = remember { exampleCalendar(today) }
    val examples = remember(data.all, data.current.id) {
        val actual = data.calendar.courses.filterNot { it.unscheduled }.distinctBy { it.name }.take(5)
        val shown = actual.ifEmpty { listOf(0, 3, 7, 9, 2).map { calendar.courses[it] } }
        shown.mapIndexed { i, item ->
            val course = item.copy(dayOfWeek = i + 1, startPeriod = 1, endPeriod = 2)
            ConflictGroup(course, listOf(course))
        }
    }
    val count = when (style.weekdays) { 1 -> 5; 2 -> 6; else -> 7 }
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val h by animateDpAsState(if (style.autoHeight) 54.dp else style.height.dp, motion.fastSpatialSpec())
    val rail by animateDpAsState(style.railWidth.dp, motion.fastSpatialSpec())
    val header by animateDpAsState(if (style.showDates) 39.dp else 23.dp, motion.defaultSpatialSpec())
    val columns by animateFloatAsState(count.toFloat(), motion.defaultSpatialSpec())
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.25f)
    BoxWithConstraints(modifier.padding(horizontal = 6.dp, vertical = 10.dp).clip(RoundedCornerShape(20.dp))
        .background(colors.surfaceContainerLow), contentAlignment = Alignment.Center) {
        if (data.wallpaper.isNotEmpty()) AsyncImage(data.wallpaper, null, modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alpha = data.options.wallpaperOpacity / 100f)
        val head = header * scale
        val width = (maxWidth - rail) / columns.coerceIn(5f, 7f)
        val zoom = minOf(1f, (maxHeight - 6.dp) / (h * 2 + head)).coerceAtLeast(.35f)
        val height = h * zoom
        Row(Modifier.fillMaxWidth().wrapContentWidth(Alignment.Start, unbounded = true), verticalAlignment = Alignment.Top) {
            Column(Modifier.width(rail.coerceAtLeast(0.dp))) {
                Spacer(Modifier.height(head * zoom))
                if (style.rail != 3) repeat(2) { i ->
                    PeriodLabel(i + 1, today, now, style, Modifier.fillMaxWidth().height(height))
                }
            }
            repeat(7) { i ->
                val d = today.monday().plusDays(i.toLong())
                Column(Modifier.width(width).graphicsLayer { alpha = (columns - i).coerceIn(0f, 1f) },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(head * zoom).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(if (style.showDates) "${d.dayLabel} ${d.dayOfMonth}" else "${d.dayLabel}",
                            fontSize = 11.sp, maxLines = 1,
                            color = if (d == today) colors.primary else colors.onSurfaceVariant)
                    }
                    Box(Modifier.fillMaxWidth().height(height * 2).then(
                        if (style.highlight && today == d) Modifier.background(colors.primaryContainer, RoundedCornerShape(12.dp))
                        else Modifier
                    )) {
                        if (style.lines > 0) HorizontalDivider(Modifier.offset(y = height), color = colors.outlineVariant)
                        if (style.lines == 2) VerticalDivider(color = colors.outlineVariant)
                        examples.getOrNull(i)?.let { group ->
                            GridCard(group, d, style, Modifier.fillMaxSize())
                        }
                        if (style.showNow && today == d) {
                            TimeIndicator(0.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GeometryOptions(s: GridLayout, presets: LayoutPresets, manage: () -> Unit, set: (GridLayout) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        val options = templates + presets.items.map { it.name to it.style }
        options.forEach { (label, template) ->
            FilterChip(selected = s == template, onClick = { set(template) }, label = { Text(label) },
                leadingIcon = if (s == template) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                shape = CircleShape)
        }
        IconButton(onClick = manage, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Bookmarks, "我的预设") }
    }
    AlignmentPicker(s.align) { set(s.copy(align = it)) }
    SectionTitle("格子尺寸")
    ToggleOption("自动铺满高度", s.autoHeight, "关闭后可单独调节每节课的高度") { set(s.copy(autoHeight = it)) }
    AnimatedVisibility(!s.autoHeight) {
        NumberOption("单节高度", s.height, 38..110) { set(s.copy(height = it)) }
    }
    NumberOption("格子宽度", s.width, 70..100, "%", 0, 4) { set(s.copy(width = it)) }
    NumberOption("上下间距", s.spacing, 0..12, index = 1, count = 4) { set(s.copy(spacing = it)) }
    NumberOption("内容边距", s.padding, 0..12, index = 2, count = 4) { set(s.copy(padding = it)) }
    NumberOption("圆角半径", s.radius, 0..26, index = 3, count = 4) { set(s.copy(radius = it)) }
    SectionTitle("卡片风格")
    ChoiceRow(listOf("填色", "侧边条", "描边"), s.cardStyle) { set(s.copy(cardStyle = it)) }
    NumberOption("背景不透明度", s.opacity, 30..100, "%") { set(s.copy(opacity = it)) }
    ToggleOption("右上角色点", s.dots) { set(s.copy(dots = it)) }
}

@Composable
private fun GridTextOptions(s: GridLayout, set: (GridLayout) -> Unit) {
    SectionTitle("文字大小")
    ToggleOption("按列宽自动调整字号", s.autoFont) { set(s.copy(autoFont = it)) }
    AnimatedVisibility(!s.autoFont) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            NumberOption("课程名字号", s.font, 9..18, "sp", 0, 2) { set(s.copy(font = it)) }
            NumberOption("辅助信息字号", s.detailFont, 8..16, "sp", 1, 2) { set(s.copy(detailFont = it)) }
        }
    }
    ToggleOption("加粗课程名", s.bold) { set(s.copy(bold = it)) }
    NumberOption("课程名最多行数", s.titleLines, 1..8, "行") { set(s.copy(titleLines = it)) }
    NumberOption("标题与信息间距", s.textSpacing, 0..10) { set(s.copy(textSpacing = it)) }
    SectionTitle("格子内显示")
    ToggleOption("上课地点", s.room, index = 0, count = 4) { set(s.copy(room = it)) }
    ToggleOption("任课教师", s.teacher, index = 1, count = 4) { set(s.copy(teacher = it)) }
    ToggleOption("课程节次", s.period, index = 2, count = 4) { set(s.copy(period = it)) }
    ToggleOption("上课周次", s.weeks, index = 3, count = 4) { set(s.copy(weeks = it)) }
    AnimatedVisibility(s.room) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle("教室格式")
            ChoiceRow(listOf("自动分行", "原文", "仅房间号"), s.roomFormat) { set(s.copy(roomFormat = it)) }
            if (s.roomFormat == 2) Hint("无法识别房间号时保留原文，详情始终展示完整地点。", Modifier.padding(10.dp))
            if (s.teacher) ToggleOption("教师排在地点前面", s.teacherFirst) { set(s.copy(teacherFirst = it)) }
        }
    }
    Hint("空间不足时优先显示课程名。点击课程可查看完整信息。", Modifier.padding(12.dp))
}

@Composable
private fun WeekOptions(s: GridLayout, set: (GridLayout) -> Unit) {
    SectionTitle("每周列数")
    ChoiceRow(listOf("全部七天", "工作日", "周一至六"), s.weekdays) { set(s.copy(weekdays = it)) }
    if (s.weekdays != 0) Hint("周末有课、遇调休或当天是周末时，会自动补上对应日期。", Modifier.padding(10.dp))
    SectionTitle("左侧时间轴")
    ChoiceRow(listOf("起止", "开始", "节次", "隐藏"), s.rail) { set(s.copy(rail = it)) }
    SectionTitle("网格线")
    ChoiceRow(listOf("无", "横线", "网格"), s.lines) { set(s.copy(lines = it)) }
    Spacer(Modifier.height(8.dp))
    ToggleOption("显示日期", s.showDates, index = 0, count = 4) { set(s.copy(showDates = it)) }
    ToggleOption("突出今天所在列", s.highlight, index = 1, count = 4) { set(s.copy(highlight = it)) }
    ToggleOption("当前时间线", s.showNow, "在上课时段标注进度", 2, 4) { set(s.copy(showNow = it)) }
    ToggleOption("收起空闲晚课", s.trimEvening, "仅保留到本周最后一节晚课", 3, 4) { set(s.copy(trimEvening = it)) }
    NumberOption("午休与晚休间距", s.breakSize, 0..26) { set(s.copy(breakSize = it)) }
}


/** Runs the actual agenda and grid with a temporary copy of this profile's preferences. */
@Composable
internal fun FullSchedulePreview(grid: Boolean, close: () -> Unit) {
    val data = LocalSchedule.current
    val now = rememberScheduleClock()
    val today = now.toLocalDate()
    val sample = data.calendar.courses.isEmpty()
    val calendar = if (sample) remember(today) { exampleCalendar(today) } else data.calendar
    val initial = remember(calendar, today, grid) { calendar.previewDate(today, grid) }
    var showWeeks by remember { mutableStateOf(false) }
    var hit by remember { mutableStateOf<CourseHit?>(null) }
    Surface(Modifier.fillMaxSize().semantics { paneTitle = if (grid) "整周预览" else "日程预览" }) {
        Box(Modifier.fillMaxSize()) {
            if (data.wallpaper.isNotEmpty()) AsyncImage(data.wallpaper, null, modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop, alpha = data.options.wallpaperOpacity / 100f)
            Column(Modifier.fillMaxSize().safeDrawingPadding().then(if (hit == null) Modifier else Modifier.clearAndSetSemantics { })) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (sample) "预览 · 示例课表" else "预览 · ${data.current.name}", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    FilledTonalButton(onClick = close, shapes = ButtonDefaults.shapes()) { Text("继续调整") }
                }
                ScheduleBody(calendar, now, true, showWeeks, { showWeeks = true }, { showWeeks = false },
                    { hit = it }, {}, previewDate = initial, previewGrid = grid)
            }
            hit?.let { CourseDetails(it, true, onClose = { hit = null }, onEdit = {}) }
        }
    }
}
