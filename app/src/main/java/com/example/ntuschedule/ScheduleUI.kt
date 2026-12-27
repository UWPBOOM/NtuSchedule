package com.example.ntuschedule

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Navigation restores the previously visible pager page. Do not replay the
 * card entrance behind a predictive gesture or on its cancellation. */
@Composable
internal fun rememberCourseEntrance(spec: AnimationSpec<Float>): State<Float> {
    val reduced = LocalSchedule.current.options.reduceMotion
    var shown by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (shown || reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        shown = true
        if (progress.value < 1f) progress.animateTo(1f, spec)
    }
    return progress.asState()
}

data class CourseHit(
    val group: ConflictGroup, val date: LocalDate, val bounds: Rect, val agenda: AgendaOrigin? = null
)

private enum class Panel { PROFILES, ADD, WEEKS, EDIT, SHARE }

@Composable
fun ScheduleScreen(onImport: () -> Unit, onSettings: () -> Unit, onProfile: (String) -> Unit, onElectricity: () -> Unit,
                   onExams: () -> Unit = {}, onRooms: () -> Unit = {}) {
    val data = LocalSchedule.current
    val now = rememberScheduleClock()
    val today = now.toLocalDate()
    var demo by rememberSaveable(data.current.id) { mutableStateOf(false) }
    val preview = demo && data.calendar.courses.isEmpty()
    val calendar = if (preview) remember(today) { exampleCalendar(today) } else data.calendar
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    DisposableEffect(data.options.keepAwake) {
        val previous = view.keepScreenOn
        if (data.options.keepAwake) view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }
    val name = if (preview) "示例课表" else data.current.name
    var panel by rememberSaveable(data.current.id) { mutableStateOf<Panel?>(null) }
    var hit by remember { mutableStateOf<CourseHit?>(null) }
    var editingId by rememberSaveable(data.current.id) { mutableStateOf<Int?>(null) }
    var editDate by rememberSaveable(data.current.id) { mutableStateOf(today) }
    val empty = calendar.courses.isEmpty()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    BackHandler(preview && panel == null && hit == null && drawer.isClosed) { demo = false }
    fun edit(course: Course?, date: LocalDate) {
        editingId = course?.id
        editDate = date
        panel = Panel.EDIT
    }

    HomeDrawer(drawer, calendar.term, today, onElectricity, onExams, onRooms) {
        if (data.wallpaper.isNotEmpty()) {
            AsyncImage(model = data.wallpaper, contentDescription = null, contentScale = ContentScale.Crop,
                alpha = data.options.wallpaperOpacity / 100f, modifier = Modifier.matchParentSize())
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().then(if (hit == null) Modifier else Modifier.clearAndSetSemantics {})) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Row(Modifier.clip(CircleShape)
                    .clickable { if (preview) demo = false else panel = Panel.PROFILES }
                    .padding(start = 4.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    AnimatedContent(name, Modifier.weight(1f, fill = false)) {
                        Text(it, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                            autoSize = TextAutoSize.StepBased(16.sp, 24.sp, 1.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(if (preview) Icons.Rounded.Close else Icons.Rounded.KeyboardArrowDown,
                        if (preview) "退出示例" else "管理课表", Modifier.padding(start = 3.dp).size(23.dp))
                }
                }
                IconButton(onClick = { panel = Panel.SHARE }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Share, "分享与导出")
                }
                IconButton(onClick = { scope.launch { drawer.open() } }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Menu, "打开侧栏")
                }
                IconButton(onClick = onSettings, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Settings, "设置")
                }
                if (preview) {
                    FilledTonalIconButton(onClick = { demo = false; onImport() }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.CloudDownload, "导入课表")
                    }
                } else FilledIconButton(onClick = { panel = Panel.ADD }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Add, "添加", Modifier.size(26.dp))
                }
            }

            AnimatedContent(targetState = empty, modifier = Modifier.fillMaxSize(), transitionSpec = {
                (fadeIn(tween(240, 65)) + scaleIn(initialScale = .96f)) togetherWith
                    (fadeOut(tween(120)) + scaleOut(targetScale = .97f))
            }) { welcome ->
                if (welcome) Welcome(onImport, { demo = true }, { edit(null, today) })
                else key(data.current.id, preview, calendar.term.start, today) {
                    ScheduleBody(calendar, now, preview, panel == Panel.WEEKS, { panel = Panel.WEEKS },
                        { panel = null }, {
                            if (data.options.haptic) haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            hit = it
                        }, { editDate = it })
                }
            }
        }
        hit?.let { current ->
            CourseDetails(current, preview, onClose = { hit = null }, onEdit = { course ->
                hit = null
                edit(course, current.date)
            })
        }
    }

    when (panel) {
        Panel.SHARE -> ShareSheet(calendar.takeIf { preview }) { panel = null }
        Panel.PROFILES -> ProfilesSheet({ panel = null }, { panel = null; onProfile(it) })
        Panel.ADD -> Sheet({ panel = null }) {
            SheetTitle("添加课程")
            SettingRow(Icons.Rounded.CloudDownload, "从教务系统导入", "智能更新课表或从本地文件导入", 0, 2,
                onClick = { panel = null; onImport() })
            SettingRow(Icons.Rounded.EditCalendar, "手动添加", "填写上课时间、周次和地点", 1, 2,
                onClick = { edit(null, if (empty) today else editDate) })
        }
        Panel.EDIT -> CourseEditor(calendar.courses.find { it.id == editingId }, editDate) { panel = null }
        else -> Unit
    }
}

@Composable
private fun Welcome(onImport: () -> Unit, sample: () -> Unit, add: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(horizontal = 36.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            CalendarArt(Modifier.size(206.dp))
            Spacer(Modifier.height(22.dp))
            Text("新学期，新课表", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text("从南通大学教务系统导入，\n或手动添加第一节课。", color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(34.dp))
            ActionButton("导入课表", Icons.Rounded.CloudDownload, action = onImport)
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = add, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Rounded.Add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("手动添加课程", fontSize = 16.sp)
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = sample) {
                Text("体验示例课表")
                Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp))
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
internal fun ScheduleBody(
    calendar: ScheduleCalendar, now: LocalDateTime, preview: Boolean, showWeeks: Boolean, openWeeks: () -> Unit,
    dismissWeeks: () -> Unit, onCourse: (CourseHit) -> Unit, onDate: (LocalDate) -> Unit,
    previewDate: LocalDate? = null, previewGrid: Boolean = false
) {
    val term = calendar.term
    val today = now.toLocalDate()
    val initial = term.clamp(previewDate ?: today)
    val data = LocalSchedule.current
    val repo = LocalRepo.current
    var weekly by rememberSaveable(data.options.startView) { mutableStateOf(if (preview) previewGrid else data.weekly) }
    val dailyPager = rememberPagerState(initialPage = (initial.toEpochDay() - term.start.toEpochDay()).toInt()) { term.weeks * 7 }
    val weekPager = rememberPagerState(initialPage = term.week(initial) - 1) { term.weeks }
    val scope = rememberCoroutineScope()
    // Keep the chosen weekday with the visible week. The inactive pager may
    // still be on today's page until its next measure pass.
    var weekday by rememberSaveable { mutableIntStateOf(initial.dayOfWeek.value) }
    var pending by remember { mutableStateOf<LocalDate?>(null) }
    val state = if (weekly) weekPager else dailyPager
    val pageDate = if (weekly) term.day(state.currentPage + 1, weekday)
        else term.start.plusDays(state.currentPage.toLong())
    val date = pending ?: pageDate
    val week = term.week(date)
    val focusDay = date.dayOfWeek.value
    LaunchedEffect(pending, pageDate) {
        if (pending != null && pending == pageDate) pending = null
    }
    val motion = MaterialTheme.motionScheme
    val compact = LocalDensity.current.fontScale > 1.15f || LocalWindowInfo.current.containerDpSize.width < 370.dp
    val haptic = LocalHapticFeedback.current
    val feedback = data.options.haptic
    LaunchedEffect(date) { onDate(date) }

    fun jump(target: LocalDate) {
        val index = if (weekly) term.week(target) - 1 else (target.toEpochDay() - term.start.toEpochDay()).toInt()
        scope.launch { state.animateScrollToPage(index, animationSpec = motion.defaultSpatialSpec()) }
    }
    fun changeView(next: Boolean, target: LocalDate = date) {
        if (weekly == next) return
        weekday = target.dayOfWeek.value
        pending = target
        if (next) weekPager.requestScrollToPage(term.week(target) - 1)
        else dailyPager.requestScrollToPage((target.toEpochDay() - term.start.toEpochDay()).toInt())
        if (feedback) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        weekly = next
        if (!preview) repo.edit { it[Prefs.weekly] = next }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 16.dp, bottom = 6.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Row(Modifier.clip(CircleShape).clickable(onClick = openWeeks)
                .padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(date, transitionSpec = {
                    val d = if (targetState > initialState) 1 else -1
                    (slideInVertically(motion.defaultSpatialSpec()) { d * it / 2 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                        (slideOutVertically(motion.fastSpatialSpec()) { -d * it / 2 } + fadeOut(motion.fastEffectsSpec()))
                }, contentKey = { it.monday() to it.monthValue }) {
                    Text(if (compact) "第 ${term.week(it)} 周" else "${it.monthValue}月 · 第 ${term.week(it)} 周", fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp, maxLines = 1, color = MaterialTheme.colorScheme.primary)
                }
                Icon(Icons.Rounded.ExpandMore, "选择周次", Modifier.size(21.dp), tint = MaterialTheme.colorScheme.primary)
            }
            }
            AnimatedVisibility(today in term && if (weekly) week != term.week(today) else today != date,
                enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                IconButton(onClick = {
                    if (weekly) weekday = today.dayOfWeek.value
                    jump(today)
                }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Today, "回到今天", tint = MaterialTheme.colorScheme.primary)
                }
            }
            Segment("日程", "周表", weekly, Modifier.width(if (compact) 126.dp else 154.dp),
                if (compact) null else Icons.Rounded.ViewAgenda to Icons.Rounded.CalendarViewWeek) { changeView(it) }
        }
        if (today !in term) {
            Text(if (today < term.start) "学期从 ${term.start.shortDate} 开始" else "本学期已结束 · ${term.lastDay.shortDate} 结束",
                Modifier.padding(start = 20.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium)
        }
        // Each pager keeps its final constraints during the transition. Only the
        // header reflows. Its moving edge carries the pager through a layer offset.
        val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.35f)
        val agendaHeader = (if (data.options.showDots) 72.dp else 60.dp) * scale
        val gridHeader = (if (data.grid.showDates) 53.dp else 38.dp) * scale
        val header = animateDpAsState(if (weekly) gridHeader else agendaHeader, motion.defaultSpatialSpec())
        val reduced = data.options.reduceMotion
        Box(Modifier.fillMaxSize().clipToBounds()) {
            WeekStrip(calendar, date, today, weekly, state, header) {
                if (weekly) changeView(false, it) else jump(it)
            }
            AnimatedContent(weekly, Modifier.fillMaxSize(), transitionSpec = {
                val sign = if (targetState) 1 else -1
                if (reduced) fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
                else (fadeIn(motion.defaultEffectsSpec()) +
                    slideInVertically(motion.defaultSpatialSpec()) { sign * it / 15 } +
                    scaleIn(motion.defaultSpatialSpec(), .964f)) togetherWith
                    (fadeOut(motion.fastEffectsSpec()) + slideOutVertically(motion.fastSpatialSpec()) { -sign * it / 18 })
            }) { grid ->
                val pager = if (grid) weekPager else dailyPager
                val inset = if (grid) gridHeader else agendaHeader
                HorizontalPager(pager, Modifier.fillMaxSize().padding(top = inset + 7.dp).graphicsLayer {
                    translationY = (header.value - inset).toPx()
                }, pageSpacing = 8.dp, verticalAlignment = Alignment.Top) { page ->
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        val distance = if (reduced) 0f else abs(pager.getOffsetDistanceInPages(page)).coerceIn(0f, 1f)
                        alpha = 1f - .26f * distance
                        scaleY = 1f - .045f * distance
                    }) {
                        if (grid) WeekGrid(calendar, page + 1, now, onCourse)
                        else Agenda(calendar, term.start.plusDays(page.toLong()), now, onCourse) {
                            if (reduced) 0f else pager.getOffsetDistanceInPages(page)
                        }
                    }
                }
            }
        }
    }
    if (showWeeks) WeekPicker(calendar, week, today, dismissWeeks) {
        dismissWeeks()
        jump(term.day(it, focusDay))
    }
}

internal data class DateIndicator(val position: Float, val opacity: Float) {
    fun coverage(column: Int) = (1f - abs(position - column) * 1.5f).coerceIn(0f, 1f) * opacity
}

internal fun dateIndicator(date: LocalDate, today: LocalDate, weekly: Boolean, offset: Float, morph: Float): DateIndicator {
    val day = date.dayOfWeek.value - 1f
    val track = if (weekly) day else day + offset
    val mode = morph.coerceIn(0f, 1f)
    val thisWeek = date.monday() == today.monday()
    val position = if (thisWeek) track + (today.dayOfWeek.value - 1 - track) * mode else track
    // Fade to zero before the date row changes week. A daily selection on
    // another week is independent of today's weekday and never visits it.
    val edge = if (weekly) abs(offset) else abs(track - track.coerceIn(0f, 6f))
    val t = (1f - 2f * edge).coerceIn(0f, 1f)
    val alpha = t * t * (3f - 2f * t) * (if (thisWeek) 1f else 1f - mode)
    return DateIndicator(position, alpha)
}

@Composable
private fun WeekStrip(
    calendar: ScheduleCalendar, date: LocalDate, today: LocalDate, weekly: Boolean, pager: PagerState,
    height: State<Dp>, choose: (LocalDate) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val grid = LocalSchedule.current.grid
    val options = LocalSchedule.current.options
    val days = if (weekly) grid.days(calendar, date.monday(), today) else 7
    val showDates = !weekly || grid.showDates
    val inset by animateDpAsState(if (weekly) grid.railWidth.dp else 12.dp, motion.defaultSpatialSpec())
    val end by animateDpAsState(if (weekly) 6.dp else 12.dp, motion.defaultSpatialSpec())
    val morph by animateFloatAsState(if (weekly) 1f else 0f, motion.defaultEffectsSpec())
    val start = date.monday()
    Box(Modifier.fillMaxWidth().padding(start = inset, end = end, bottom = 7.dp).height(height.value)) {
        // One permanent indicator. The active pager drives both the highlight
        // and its text, including reversals at the half-page boundary.
        val indicator = remember(pager, date, today, weekly) {
            derivedStateOf { dateIndicator(date, today, weekly, pager.currentPageOffsetFraction, morph) }
        }
        Box(Modifier.fillMaxWidth(1f / days).fillMaxHeight().graphicsLayer {
            val frame = indicator.value
            translationX = frame.position * size.width
            alpha = frame.opacity
        }.padding(horizontal = 3.dp).background(colors.primary, CircleShape))
        Row(Modifier.fillMaxSize().selectableGroup()) {
            repeat(days) { i ->
                val d = start.plusDays(i.toLong())
                // Only recompose at contrast boundaries. Interpolating both
                // colors through their midpoint briefly hides today's number.
                val fg by remember(indicator, i, colors) {
                    derivedStateOf {
                        val coverage = indicator.value.coverage(i)
                        when {
                            coverage >= .56f -> colors.onPrimary
                            d == today && coverage < .16f -> colors.primary
                            else -> colors.onSurface
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                    .semantics {
                        contentDescription = "${d.shortDate} 星期${d.dayLabel}，${calendar[d].size} 门课"
                        selected = d == (if (weekly) today else date)
                    }
                    .clickable { choose(d) }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text("${d.dayLabel}", color = fg.copy(alpha = .8f), fontSize = 12.sp, lineHeight = 16.sp)
                    if (showDates) Text(d.dayOfMonth.toString(), modifier = Modifier.graphicsLayer {
                        if (weekly && !options.reduceMotion) {
                            val offset = pager.currentPageOffsetFraction
                            translationX = -offset * 12.dp.toPx()
                            alpha = 1f - abs(offset) * .9f
                        }
                    }, fontWeight = FontWeight.Bold, color = fg, fontSize = 18.sp, lineHeight = 24.sp)
                    if (!weekly && options.showDots) {
                        Row(Modifier.padding(top = 4.dp).height(5.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            calendar[d].take(3).forEach { course ->
                                val dot = com.example.ntuschedule.ui.theme.ink(course.colorIndex, LocalSchedule.current.palette).accent
                                Canvas(Modifier.size(4.dp)) {
                                    drawCircle(lerp(dot, colors.onPrimary, indicator.value.coverage(i)))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekPicker(calendar: ScheduleCalendar, week: Int, today: LocalDate, close: () -> Unit, choose: (Int) -> Unit) {
    val current = calendar.term.week(today)
    Sheet(close) {
        SheetTitle("选择周次")
        val colors = MaterialTheme.colorScheme
        val count = calendar.term.weeks
        (1..count).chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in row) {
                    val bg = if (i == week) colors.primary else if (i == current) colors.primaryContainer else colors.surfaceContainerHigh
                    val d = calendar.term.day(i, 1)
                    Surface(onClick = { choose(i) }, modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(if (i == week) 28.dp else 14.dp), color = bg) {
                        Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (i == current) "本周" else "第${i}周", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("${d.monthValue}/${d.dayOfMonth}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Hint("第 1 周从 ${calendar.term.start} 开始", Modifier.padding(start = 4.dp, top = 10.dp))
    }
}

internal fun exampleCalendar(today: LocalDate): ScheduleCalendar {
    val names = listOf("高等数学", "大学英语", "数据结构", "大学物理", "线性代数", "中国近代史", "程序设计")
    val rooms = listOf("逸夫楼 302", "主教学楼 205", "计算机楼 408", "理科楼 101", "综合楼 203", "主教学楼 107", "计算机楼 305")
    val teachers = listOf("周老师", "陈老师", "张老师", "许老师", "王老师", "吴老师", "顾老师")
    val rows = listOf(
        listOf(1,1,2,0), listOf(1,3,5,1), listOf(1,8,9,2),
        listOf(2,1,2,3), listOf(2,6,7,4), listOf(2,10,11,5),
        listOf(3,3,4,0), listOf(3,6,7,1), listOf(3,8,9,6),
        listOf(4,1,2,4), listOf(4,3,5,2), listOf(4,10,11,3),
        listOf(5,1,2,1), listOf(5,3,4,0), listOf(5,6,7,2), listOf(5,8,9,5),
        listOf(6,3,5,6)
    )
    return ScheduleCalendar(today.monday().minusWeeks(7), rows.mapIndexed { index, (day, start, end, id) ->
        Course(id = index + 1, name = names[id], teacher = teachers[id], room = rooms[id], dayOfWeek = day,
            startPeriod = start, endPeriod = end, weeks = (1..18).joinToString(","), colorIndex = id)
    }, emptyList())
}
