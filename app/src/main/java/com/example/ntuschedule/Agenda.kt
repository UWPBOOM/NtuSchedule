package com.example.ntuschedule

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@Composable
fun Agenda(calendar: ScheduleCalendar, date: LocalDate, now: LocalDateTime, open: (CourseHit) -> Unit, offset: () -> Float) {
    val bells = LocalSchedule.current.bells
    val options = LocalSchedule.current.options
    val all = calendar[date]
    val isToday = date == now.toLocalDate()
    val classes = if (isToday && options.hideFinished) all.filter { bells.end(it, date) > now.toLocalTime() } else all
    val live = if (isToday) all.firstOrNull { now.toLocalTime() < bells.end(it, date) } else all.firstOrNull()
    val other = calendar.practices(calendar.term.week(date))
    val motion = MaterialTheme.motionScheme
    val intro = rememberCourseEntrance(motion.slowSpatialSpec())
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 690.dp).fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 24.dp)) {
            if (options.showFocus) AnimatedContent(live, transitionSpec = {
                (fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { it / 6 }) togetherWith
                    (fadeOut(motion.fastEffectsSpec()) + slideOutVertically(motion.fastSpatialSpec()) { -it / 7 })
            }) { course -> FocusCard(date, course, now, all.isEmpty(), open, offset) }
            Row(Modifier.fillMaxWidth().padding(start = 5.dp, end = 6.dp, top = 23.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (!isToday) "星期${date.dayLabel}" else if (options.hideFinished) "剩余课程" else "今日课程", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                Text(classes.size.toString(), Modifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                    .padding(horizontal = 9.dp, vertical = 3.dp), fontWeight = FontWeight.Bold,
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.weight(1f))
                Hint(if (isToday) "${date.shortDate}  星期${date.dayLabel}" else date.shortDate)
            }
            if (classes.isEmpty()) {
                Hint(if (all.isEmpty()) "这一天没有排课。" else "今天的课程都已结束。", Modifier.padding(start = 5.dp, top = 4.dp))
            }
            classes.forEachIndexed { i, course ->
                val active = isToday && now.toLocalTime() >= bells.start(course, date) && now.toLocalTime() < bells.end(course, date)
                val overlaps = classes.count { it.startPeriod <= course.endPeriod && it.endPeriod >= course.startPeriod } > 1
                AgendaCard(course, date, options, active, overlaps, Modifier.fillMaxWidth().padding(bottom = options.agenda.gap.dp).graphicsLayer {
                    val delay = i.coerceAtMost(6) * .055f
                    val fraction = ((intro.value - delay) / (1f - delay)).coerceIn(0f, 1.03f)
                    alpha = fraction.coerceAtMost(1f)
                    translationY = (1f - fraction) * 25.dp.toPx()
                    translationX = offset() * (i.coerceAtMost(5) + 1) * 5.dp.toPx()
                }, open)
            }
            if (other.isNotEmpty()) PracticeList(other, date, open)
        }
    }
}

@Composable
private fun FocusCard(
    date: LocalDate, course: Course?, now: LocalDateTime, freeDay: Boolean, open: (CourseHit) -> Unit, offset: () -> Float
) {
    val bells = LocalSchedule.current.bells
    val today = date == now.toLocalDate()
    val minutes = course?.let { ChronoUnit.MINUTES.between(now.toLocalTime(), bells.start(it, date)) } ?: 0
    val running = if (today && course != null) bells.progress(course, date, now.toLocalTime()) else null
    val label = when {
        course == null -> if (freeDay) "自由时间" else "今日进度"
        !today -> "第一节课"
        running != null && running.breakMinutes > 0 -> "课间休息"
        running != null -> "正在上课"
        else -> "下一节课"
    }
    val title = course?.title ?: if (freeDay) (if (today) "今天没有课" else "这天没有课") else "今天的课上完了"
    val compact = LocalDensity.current.fontScale > 1.15f || LocalWindowInfo.current.containerDpSize.width < 380.dp
    val sub = if (course == null) {
        if (freeDay) "留一点时间给自己" else "好好休息，明天见"
    } else "${bells.start(course, date)} – ${bells.end(course, date)}" + (if (compact) "\n" else "   ·   ") + course.room
    val colors = MaterialTheme.colorScheme
    val origin = rememberAgendaOrigin(colors.primary, 32.dp)
    Box(Modifier.fillMaxWidth().agendaSurface(origin)
        .then(if (course != null) Modifier.pressable { open(origin.hit(course, date)) } else Modifier)) {
        OrbitArt(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).size(if (compact) 85.dp else 112.dp),
            free = course == null, progress = running?.fraction, phase = offset)
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, top = 19.dp, bottom = 19.dp,
            end = if (compact) 90.dp else 109.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(if (course == null) Icons.Rounded.WbSunny else Icons.Rounded.Schedule, null,
                    Modifier.size(17.dp), tint = colors.onPrimary)
                Text(label, fontWeight = FontWeight.SemiBold, color = colors.onPrimary, fontSize = 13.sp)
                if (running != null && running.breakMinutes > 0) {
                    Text("${running.breakMinutes} 分钟后继续", fontSize = 12.sp, color = colors.onPrimary.copy(alpha = .86f), maxLines = 1)
                } else if (course != null && today && minutes in 1..119) {
                    Text("$minutes 分钟后", fontSize = 12.sp, color = colors.onPrimary.copy(alpha = .86f), maxLines = 1)
                }
            }
            Spacer(Modifier.height(11.dp))
            Text(title, fontWeight = FontWeight.Bold, color = colors.onPrimary, fontSize = 25.sp, lineHeight = 32.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(7.dp))
            Text(sub, fontSize = 14.sp, lineHeight = 20.sp, color = colors.onPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (running != null) {
                val progress by animateFloatAsState(running.fraction, MaterialTheme.motionScheme.defaultEffectsSpec())
                Spacer(Modifier.height(14.dp))
                LinearProgressIndicator({ progress }, Modifier.fillMaxWidth(), color = colors.onPrimary,
                    trackColor = colors.onPrimary.copy(alpha = .25f))
            }
        }
    }
}

@Composable
fun PracticeList(items: List<Course>, date: LocalDate, open: (CourseHit) -> Unit) {
    SectionTitle("本周实践 · 时间待定")
    val colors = MaterialTheme.colorScheme
    items.forEachIndexed { i, course ->
        val origin = rememberAgendaOrigin(colors.surfaceContainerLowest, groupShape(i, items.size))
        Box(Modifier.agendaSurface(origin).pressable { open(origin.hit(course, date)) }) {
            SettingRowContent(Icons.AutoMirrored.Rounded.Assignment, course.title, course.teacher) {
                Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(3.dp))
    }
}
