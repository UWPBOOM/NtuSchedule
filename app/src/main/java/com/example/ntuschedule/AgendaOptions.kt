package com.example.ntuschedule

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import coil3.compose.AsyncImage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ntuschedule.ui.theme.ink
import java.time.LocalDate

@Composable
internal fun AgendaCard(
    course: Course, date: LocalDate, options: ViewOptions, active: Boolean, overlaps: Boolean,
    modifier: Modifier, open: ((CourseHit) -> Unit)? = null
) {
    val s = options.agenda
    val bells = LocalSchedule.current.bells
    val ink = ink(course.colorIndex, LocalSchedule.current.palette)
    val motion = MaterialTheme.motionScheme
    val radius = if (open == null) animateDpAsState(s.radius.dp, motion.fastSpatialSpec()).value else s.radius.dp
    val height = if (open == null) animateDpAsState(s.height.dp, motion.defaultSpatialSpec()).value else s.height.dp
    val x = s.alignment.toFloat() - 1f
    val edge = if (open == null) animateFloatAsState(x, motion.defaultSpatialSpec()).value else x
    val alignment = BiasAlignment(edge.coerceIn(-1f, 1f), 0f)
    val y = s.vertical.toFloat() - 1f
    val baseline = if (open == null) animateFloatAsState(y, motion.defaultSpatialSpec()).value else y
    val title = if (s.shortTitle) LocalSchedule.current.gridTitle(course) else course.title
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    val paper = when (s.cardStyle) {
        1 -> lerp(ink.paper, surface, .32f)
        2 -> lerp(ink.paper, surface, .79f)
        else -> ink.paper
    }.copy(alpha = s.opacity / 100f)
    val bg = if (open == null) animateColorAsState(paper, motion.fastEffectsSpec()).value else paper
    val textAlignment = when (s.alignment) { 0 -> TextAlign.Start; 1 -> TextAlign.Center; else -> TextAlign.End }
    val fields = buildList {
        if (options.showTeacher && s.teacherFirst) add(course.teacher)
        if (options.showRoom) add(if (s.roomNumber) formatRoom(course.room, 2) else course.room)
        if (options.showTeacher && !s.teacherFirst) add(course.teacher)
        if (options.showPeriod) add(course.periodLabel)
        if (s.showWeeks) add(course.weekNumbers().weekLabel())
    }.filter { it.isNotBlank() && it != "未指定" }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
        Column(Modifier.padding(start = 4.dp).width(62.dp * scale), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val byPeriod = s.timeAxis == 2
            val first = if (byPeriod) {
                if (course.startPeriod == course.endPeriod) "${course.startPeriod}" else "${course.startPeriod}–${course.endPeriod}"
            } else bells.start(course, date).toString()
            Text(first, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            if (s.timeAxis != 1) Text(if (byPeriod) "节" else bells.end(course, date).toString(),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1)
        }
        val shape = RoundedCornerShape(radius.coerceAtLeast(0.dp))
        val origin = if (open != null) rememberAgendaOrigin(bg, radius) else null
        val mark = options.showMarks || overlaps
        val narrow = LocalDensity.current.fontScale > 1.18f ||
            androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.width < 370.dp
        val inset = if (!mark) 0.dp else if (narrow) 27.dp else 38.dp
        val centered = s.alignment == 1 && !narrow
        Box(Modifier.weight(1f)
            .then(if (origin == null) Modifier.clip(shape).background(bg) else Modifier.agendaSurface(origin))
            .then(if (s.cardStyle == 1) Modifier.drawBehind {
                drawRect(ink.accent, size = Size(4.dp.toPx(), size.height))
            } else Modifier)
            .then(when {
                active -> Modifier.border(2.dp, ink.accent, shape)
                s.cardStyle == 2 -> Modifier.border(1.dp, ink.accent, shape)
                else -> Modifier
            })
            .then(if (open == null || origin == null) Modifier else Modifier.pressable {
                open(origin.hit(course, date))
            })
            .heightIn(min = height.coerceAtLeast(48.dp))
            .padding(horizontal = if (narrow) 11.dp else 15.dp, vertical = if (s.height < 70) 6.dp else 11.dp),
            contentAlignment = BiasAlignment(0f, baseline.coerceIn(-1f, 1f))) {
            val start = if (s.markAtStart || centered) inset else 0.dp
            val end = if (!s.markAtStart || centered) inset else 0.dp
            Column(Modifier.fillMaxWidth().padding(start = start, end = end),
                verticalArrangement = Arrangement.spacedBy(s.textSpacing.dp)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = alignment) {
                    Text(title, color = ink.text, fontWeight = if (s.bold) FontWeight.Bold else FontWeight.Normal,
                        textAlign = textAlignment, fontSize = s.titleSize.sp, lineHeight = (s.titleSize + 5).sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (fields.isNotEmpty()) Box(Modifier.fillMaxWidth(), contentAlignment = alignment) {
                    Text(fields.joinToString(if (s.separateFields) "\n" else "  ·  "), color = ink.text.copy(alpha = .86f),
                        fontSize = s.detailSize.sp, lineHeight = (s.detailSize + 6).sp, textAlign = textAlignment,
                        maxLines = if (s.separateFields) fields.size + 1 else 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (mark) {
                val at = if (s.markAtStart) Alignment.CenterStart else Alignment.CenterEnd
                if (overlaps) Icon(Icons.Rounded.ErrorOutline, "时间冲突", modifier = Modifier.align(at), tint = ink.text)
                else SubjectMark(course.colorIndex, ink, Modifier.align(at).size(if (narrow) 21.dp else if (s.height < 70) 25.dp else 32.dp))
            }
        }
    }
}

private val agendaSaver = Saver<AgendaStyle, String>(
    save = { ViewOptions(agenda = it).encode() }, restore = { ViewOptions.read(it).agenda }
)

@Composable
internal fun AgendaOptionsScreen(back: () -> Unit) {
    val data = LocalSchedule.current
    val repo = LocalRepo.current
    val original = data.options.agenda
    var style by rememberSaveable(stateSaver = agendaSaver) { mutableStateOf(original) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var full by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val motion = MaterialTheme.motionScheme
    val vibrate = LocalHapticFeedback.current
    fun exit() {
        if (style == original) back() else confirm = true
    }
    fun save() {
        val draft = style
        repo.edit { prefs ->
            prefs[Prefs.options] = ViewOptions.read(prefs[Prefs.options]).copy(agenda = draft).encode()
        }
        if (data.options.haptic) vibrate.performHapticFeedback(HapticFeedbackType.Confirm)
        confirm = false
        back()
    }

    val today = remember { LocalDate.now() }
    val calendar = remember(data, today) {
        data.calendar.takeIf { it.courses.any { course -> !course.unscheduled } } ?: exampleCalendar(today)
    }
    val day = remember(calendar) { calendar.previewDate(today, grid = false) }
    val examples = remember(calendar) { calendar.previewLessons(day) }
    val options = data.options.copy(agenda = style)
    val origin = remember { PreviewOrigin() }
    val dirty = style != original
    Scaffold(modifier = Modifier.editorBack(full, dirty) { confirm = true }, topBar = {
        TopAppBar(title = {
            Text("日程卡片样式", fontSize = 19.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }, navigationIcon = {
            IconButton(onClick = { exit() }, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回")
            }
        }, actions = {
            IconButton(onClick = { full = true }, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Visibility, "日程预览")
            }
            IconButton(onClick = { style = original }, enabled = style != original, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.AutoMirrored.Rounded.Undo, "撤销本次修改")
            }
            Button(onClick = { save() }, shapes = ButtonDefaults.shapes(), contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.padding(end = 10.dp)) { Text("完成") }
        })
    }) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val previewLimit = (maxHeight * .34f).coerceAtMost(if (examples.size > 1) 260.dp else 158.dp)
            val split = maxWidth >= 650.dp || maxHeight < 360.dp && maxWidth > 510.dp
            val preview: @Composable (Modifier) -> Unit = { modifier ->
                val gap by animateDpAsState(style.gap.dp, motion.fastSpatialSpec())
                Box(modifier.padding(horizontal = 6.dp, vertical = 9.dp).previewOrigin(origin).clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable(onClickLabel = "打开日程预览") { full = true }, contentAlignment = Alignment.Center) {
                    if (data.wallpaper.isNotEmpty()) AsyncImage(data.wallpaper, null, modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop, alpha = options.wallpaperOpacity / 100f)
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(gap.coerceAtLeast(0.dp))) {
                        examples.forEachIndexed { index, course ->
                            AgendaCard(course, day, options, index == 0, false, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
            val controls: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier.padding(horizontal = 16.dp)) {
                    ChoiceRow(listOf("布局", "文字", "信息"), tab) { tab = it }
                    AnimatedContent(tab, modifier = Modifier.weight(1f).fillMaxWidth(), transitionSpec = {
                        val sign = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(motion.defaultSpatialSpec()) { sign * it / 9 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                            (slideOutHorizontally(motion.fastSpatialSpec()) { -sign * it / 9 } + fadeOut(motion.fastEffectsSpec()))
                    }) { page ->
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 10.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AgendaControls(page, options) { style = it }
                        }
                    }
                }
            }
            if (split) Row(Modifier.fillMaxSize()) {
                preview(Modifier.weight(1f).fillMaxHeight())
                controls(Modifier.weight(1f).fillMaxHeight())
            } else Column(Modifier.widthIn(max = 620.dp).fillMaxSize()) {
                preview(Modifier.fillMaxWidth().height(previewLimit))
                controls(Modifier.weight(1f))
            }
        }
    }
    EditorPreview(full, origin, { full = false }) {
        val draft = remember(data, style) { data.previewAgenda(style) }
        CompositionLocalProvider(LocalSchedule provides draft) {
            FullSchedulePreview(grid = false) { full = false }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("保存样式修改？") },
        text = { Text("保存后会应用到所有课表的日程卡片。") },
        confirmButton = { TextButton(onClick = { save() }) { Text("保存") } },
        dismissButton = { TextButton(onClick = { confirm = false; back() }) { Text("放弃修改") } })
}

@Composable
private fun AgendaControls(page: Int, options: ViewOptions, set: (AgendaStyle) -> Unit) {
    val s = options.agenda
    when (page) {
        0 -> {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("默认" to AgendaStyle(), "紧凑" to AgendaStyle.compact, "舒展" to AgendaStyle.spacious)
                    .forEach { (label, style) ->
                        FilterChip(selected = s == style, onClick = { set(style) }, label = { Text(label) },
                            leadingIcon = if (s == style) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                            shape = CircleShape)
                    }
            }
            AlignmentPicker(s.position) { set(s.aligned(it)) }
            SectionTitle("卡片尺寸")
            NumberOption("最小高度", s.height, 54..128, index = 0, count = 3) { set(s.copy(height = it)) }
            NumberOption("卡片间距", s.gap, 0..22, index = 1, count = 3) { set(s.copy(gap = it)) }
            NumberOption("圆角半径", s.radius, 0..40, index = 2, count = 3) { set(s.copy(radius = it)) }
            SectionTitle("卡片风格")
            ChoiceRow(listOf("填色", "侧边条", "描边"), s.cardStyle) { set(s.copy(cardStyle = it)) }
            NumberOption("背景不透明度", s.opacity, 30..100, "%") { set(s.copy(opacity = it)) }
            if (options.showMarks) ToggleOption("把课程图案放在左边", s.markAtStart) { set(s.copy(markAtStart = it)) }
        }
        1 -> {
            SectionTitle("文字大小")
            NumberOption("课程名字号", s.titleSize, 13..24, "sp", 0, 2) { set(s.copy(titleSize = it)) }
            NumberOption("辅助信息字号", s.detailSize, 10..20, "sp", 1, 2) { set(s.copy(detailSize = it)) }
            NumberOption("标题与信息间距", s.textSpacing, 0..14) { set(s.copy(textSpacing = it)) }
            ToggleOption("加粗课程名", s.bold, index = 0, count = 2) { set(s.copy(bold = it)) }
            ToggleOption("使用课程简称", s.shortTitle, "在「课程简称与配色」中设置，详情始终保留原名。", 1, 2) {
                set(s.copy(shortTitle = it))
            }
        }
        else -> {
            SectionTitle("左侧时间轴")
            ChoiceRow(listOf("起止时间", "开始时间", "节次"), s.timeAxis) { set(s.copy(timeAxis = it)) }
            SectionTitle("辅助信息")
            ToggleOption("辅助信息分行", s.separateFields, index = 0, count = 2) { set(s.copy(separateFields = it)) }
            ToggleOption("显示上课周次", s.showWeeks, index = 1, count = 2) { set(s.copy(showWeeks = it)) }
            if (options.showRoom) {
                ToggleOption("仅显示房间号", s.roomNumber, "无法识别房间号时保留完整地点。") {
                    set(s.copy(roomNumber = it))
                }
                if (options.showTeacher) ToggleOption("教师排在地点前面", s.teacherFirst) { set(s.copy(teacherFirst = it)) }
            }
            Hint("地点、教师、节次和课程图案可在「日程与操作」开关。", Modifier.padding(12.dp))
        }
    }
}
