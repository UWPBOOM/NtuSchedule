package com.example.ntuschedule

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ntuschedule.ui.theme.ink
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.min

@Composable
fun WeekGrid(calendar: ScheduleCalendar, week: Int, now: LocalDateTime, open: (CourseHit) -> Unit) {
    val data = LocalSchedule.current
    val style = data.grid
    val bells = data.bells
    val monday = calendar.term.day(week, 1)
    val today = now.toLocalDate()
    val times = if (today.monday() == monday) today else monday
    val practices = calendar.practices(week)
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val enter = rememberCourseEntrance(motion.defaultSpatialSpec())
    val rows = style.periods(calendar, monday)
    val columns = style.days(calendar, monday, today)
    BoxWithConstraints(Modifier.fillMaxSize().padding(end = 6.dp, bottom = 4.dp)) {
        val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
        val rail = style.railWidth.dp
        val gap = style.breakSize.dp
        val breaks = if (rows > 9) 2 else 1
        val h = if (style.autoHeight) ((maxHeight - gap * breaks - 2.dp) / rows).coerceAtLeast(49.dp * scale)
            else style.height.dp
        val width = (maxWidth - rail) / columns
        val total = h * rows + gap * breaks
        fun top(p: Int) = h * (p - 1) + when { p > 9 -> gap * 2; p > 5 -> gap; else -> 0.dp }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().height(total)) {
                Box(Modifier.fillMaxHeight().width(rail)) {
                    if (style.rail < 3) for (i in 1..rows) {
                        PeriodLabel(i, times, now, style, Modifier.offset(y = top(i)).height(h).fillMaxWidth())
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (style.lines != 0) Canvas(Modifier.fillMaxSize()) {
                        val line = colors.outlineVariant.copy(alpha = .52f)
                        for (i in 1..rows) {
                            val y = top(i).toPx()
                            drawLine(line, Offset(0f, y), Offset(size.width, y), 1f)
                        }
                        if (style.lines == 2) for (i in 1 until columns) {
                            val x = size.width * i / columns
                            drawLine(line, Offset(x, 0f), Offset(x, size.height), 1f)
                        }
                    }
                    repeat(columns) { i ->
                        val date = monday.plusDays(i.toLong())
                        val groups = remember(calendar, date) { ScheduleConflictResolver.resolveDay(calendar[date]) }
                        Box(Modifier.width(width).offset(x = width * i).fillMaxHeight()) {
                            if (date == today && style.highlight) Box(Modifier.fillMaxSize().padding(horizontal = 1.dp)
                                .background(colors.primaryContainer.copy(alpha = .46f), RoundedCornerShape(14.dp)))
                            groups.forEach { group ->
                                val y = top(group.start)
                                val height = top(group.end) + h - y
                                GridCard(group, date, style, Modifier.offset(y = y).height(height).fillMaxWidth()
                                    .graphicsLayer {
                                        val delay = i * .032f + group.start * .012f
                                        val p = ((enter.value - delay) / (1f - delay)).coerceIn(0f, 1.04f)
                                        alpha = min(p, 1f)
                                        translationY = (1 - p) * 22.dp.toPx()
                                        scaleX = .88f + .12f * p
                                        scaleY = scaleX
                                    }, open)
                            }
                            if (date == today && style.showNow) {
                                val t = now.toLocalTime()
                                val period = (1..rows).firstOrNull { t >= bells.period(date, it).start && t < bells.period(date, it).end }
                                if (period != null) {
                                    val progress = bells.fraction(date, period, t)
                                    TimeIndicator(top(period) + h * progress)
                                }
                            }
                        }
                    }
                }
            }
            if (bells.mode == ClockMode.AUTO && style.rail <= 1 && monday.isSummer != monday.plusDays(6).isSummer) {
                Hint("本周跨作息季节，左侧时间按${times.shortDate}显示。点课程查看当天时间。", Modifier.padding(12.dp))
            }
            if (practices.isNotEmpty()) PracticeList(practices, monday, open)
        }
    }
}

@Composable
fun PeriodLabel(i: Int, date: LocalDate, now: LocalDateTime, style: GridLayout, modifier: Modifier) {
    val p = LocalSchedule.current.bells.period(date, i)
    val active = date == now.toLocalDate() && now.toLocalTime() >= p.start && now.toLocalTime() < p.end
    val colors = MaterialTheme.colorScheme
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(i.toString(), color = if (active && style.showNow) colors.primary else colors.onSurface,
            fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        if (style.rail <= 1) Text(if (style.rail == 1) p.start.toString() else "${p.start}\n${p.end}",
            fontSize = 9.sp, lineHeight = 11.sp, maxLines = 2,
            textAlign = TextAlign.Center, color = colors.onSurfaceVariant)
    }
}

@Composable
fun TimeIndicator(y: Dp) {
    val color = MaterialTheme.colorScheme.error
    Row(Modifier.fillMaxWidth().offset(y = y - 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(color, CircleShape))
        Box(Modifier.weight(1f).height(1.dp).background(color.copy(alpha = .25f)))
        Box(Modifier.width(5.dp).height(2.dp).background(color, CircleShape))
    }
}

private val fourCharacters = Regex("[一-鿿]{4}")

/** The editor and the weekly timetable deliberately use the same measurement and drawing code. */
@Composable
fun GridCard(
    group: ConflictGroup, date: LocalDate, style: GridLayout, modifier: Modifier,
    open: ((CourseHit) -> Unit)? = null,
    displayName: String = LocalSchedule.current.gridTitle(group.mainCourse)
) {
    val course = group.mainCourse
    val ink = ink(course.colorIndex, LocalSchedule.current.palette)
    val colors = MaterialTheme.colorScheme
    val bounds = remember { mutableStateOf(Rect.Zero) }
    val motion = MaterialTheme.motionScheme
    val radius = if (open == null) animateDpAsState(style.radius.dp, motion.fastSpatialSpec()).value else style.radius.dp
    val shape = RoundedCornerShape(radius.coerceAtLeast(0.dp))
    val targetColor = when (style.cardStyle) {
        1 -> lerp(ink.paper, colors.surfaceContainerLowest, .32f)
        2 -> lerp(ink.paper, colors.surfaceContainerLowest, .79f)
        else -> ink.paper
    }
    val paper = if (open == null) animateColorAsState(targetColor, motion.fastEffectsSpec()).value else targetColor
    val fill = if (open == null) animateFloatAsState(style.width / 100f, motion.fastSpatialSpec()).value else style.width / 100f
    val accent = style.cardStyle == 1
    val edge = if (style.cardStyle == 2) Modifier.border(1.dp, ink.accent, shape) else Modifier
    val targetX = (style.align % 3 - 1).toFloat()
    val targetY = (style.align / 3 - 1).toFloat()
    val x = if (open == null) animateFloatAsState(targetX, motion.defaultSpatialSpec()).value else targetX
    val y = if (open == null) animateFloatAsState(targetY, motion.defaultSpatialSpec()).value else targetY
    val alignment = BiasAlignment(x.coerceIn(-1f, 1f), y.coerceIn(-1f, 1f))
    val textAlign = when (style.align % 3) { 0 -> TextAlign.Start; 2 -> TextAlign.End; else -> TextAlign.Center }
    val textEdge = if (style.align % 3 == 1) Alignment.CenterHorizontally else if (style.align % 3 == 0) Alignment.Start else Alignment.End
    Box(modifier, contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.fillMaxWidth(fill.coerceIn(.70f, 1f)).fillMaxHeight()
            .padding(vertical = (style.spacing / 2f).dp)
            .onGloballyPositioned { bounds.value = it.boundsInRoot() }
            .clip(shape).background(paper.copy(alpha = style.opacity / 100f)).then(edge)
            .then(if (open == null) Modifier else Modifier.semantics(mergeDescendants = true) {
                contentDescription = "星期${date.dayLabel}，${course.periodLabel}，${course.title}，${course.room}" +
                    if (group.conflict) "，共${group.allCourses.size}门课程冲突" else ""
            }.pressable { open(CourseHit(group, date, bounds.value)) }), contentAlignment = alignment) {
            val font = if (style.autoFont) when { maxWidth < 38.dp -> 10; maxWidth < 48.dp -> 11; else -> 12 } else style.font
            val sub = if (style.autoFont) (font - 1).coerceAtMost(10) else style.detailFont
            val density = LocalDensity.current
            val line = with(density) { (font + 3).sp.toDp() }
            val subLine = with(density) { (sub + 2).sp.toDp() }
            val corner = if (style.align % 3 != 1 && style.align / 3 != 1) style.radius.dp * .24f else 0.dp
            val inset = style.padding.dp.coerceAtLeast(corner).coerceAtMost(((maxHeight - line) / 2).coerceAtLeast(0.dp))
            val horizontal = inset.coerceAtMost(((maxWidth - line - 3.dp) / 2).coerceAtLeast(0.dp))
            val extra = if (accent) 3.dp else 0.dp
            val contentWidth = maxWidth - horizontal * 2 - extra
            val narrow = contentWidth < with(density) { sub.sp.toDp() } * 6
            val textSpacing = style.textSpacing.dp
            val fields = buildList {
                if (style.teacher && style.teacherFirst) add(course.teacher)
                if (style.room) add(style.roomLabel(course.room, narrow))
                if (style.teacher && !style.teacherFirst) add(course.teacher)
                if (style.period) add(course.periodLabel.replace(" ", ""))
                if (style.weeks) add(course.weekNumbers().weekLabel())
            }
            val budget = maxHeight - inset * 2
            val maxLines = ((budget - subLine * fields.sumOf { value -> 1 + value.count { it == '\n' } } - textSpacing) / line).toInt()
                .coerceAtLeast(if (budget >= line * 2) 2 else 1).coerceAtMost(style.titleLines)
            val title = if (maxLines > 1 && maxWidth - horizontal * 2 - extra < with(density) { font.sp.toDp() } * 4 &&
                displayName.matches(fourCharacters)) displayName.take(2) + "\n" + displayName.takeLast(2) else displayName
            if (accent) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(3.dp).background(ink.accent))
            Column(Modifier.padding(start = horizontal + extra, end = horizontal, top = inset, bottom = inset),
                horizontalAlignment = textEdge, verticalArrangement = Arrangement.spacedBy(textSpacing)) {
                Text(title, fontSize = font.sp, lineHeight = (font + 3).sp,
                    fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Normal,
                    color = ink.text, textAlign = textAlign, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
                if (fields.isNotEmpty() && budget >= line + subLine + textSpacing) {
                    Text(fields.joinToString("\n"), fontSize = sub.sp, lineHeight = (sub + 2).sp,
                        color = ink.text.copy(alpha = .91f), textAlign = textAlign, overflow = TextOverflow.Ellipsis)
                }
            }
            if (style.dots && !group.conflict) Box(Modifier.align(Alignment.TopEnd).padding(4.dp)
                .size(5.dp).background(ink.accent, CircleShape))
            if (group.conflict) {
                Text(group.allCourses.size.toString(), Modifier.align(Alignment.TopEnd)
                    .background(colors.error, CircleShape).padding(horizontal = 4.dp),
                    color = colors.onError, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
