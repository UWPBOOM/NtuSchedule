package com.example.ntuschedule

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal fun LocalDateTime.atCampus() = atZone(ZoneId.systemDefault()).withZoneSameInstant(campusZone).toLocalDateTime()
internal fun campusStamp(millis: Long): String = Instant.ofEpochMilli(millis).atZone(campusZone)
    .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))

@Composable
internal fun TermControl(term: AcademicTerm, select: (AcademicTerm) -> Unit) {
    val first = term.semester == 3
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                select(if (first) AcademicTerm(term.year - 1, 12) else AcademicTerm(term.year, 3))
            }, enabled = term.year > 1900) { Icon(Icons.Rounded.ChevronLeft, "上一学期") }
            Text(term.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            IconButton(onClick = {
                select(if (first) AcademicTerm(term.year, 12) else AcademicTerm(term.year + 1, 3))
            }, enabled = term.year < 2200) { Icon(Icons.Rounded.ChevronRight, "下一学期") }
        }
    }
}

@Composable
internal fun ExamScreen(back: () -> Unit) {
    val data = LocalSchedule.current
    val repo = LocalRepo.current
    val now = rememberScheduleClock().atCampus()
    val initial = AcademicTerm.at(now.toLocalDate())
    var year by rememberSaveable { mutableIntStateOf(initial.year) }
    var semester by rememberSaveable { mutableIntStateOf(initial.semester) }
    val term = AcademicTerm(year, semester)
    val cached = remember(data, term) { data.exams(term) }
    var browsing by remember { mutableStateOf(false) }
    var clear by remember { mutableStateOf(false) }
    var message by remember(term) { mutableStateOf<String?>(null) }
    var fresh by remember(term) { mutableStateOf<ExamList?>(null) }
    val result = fresh ?: cached
    if (browsing) {
        PortalScreen(term, { browsing = false }, { raw, _ ->
            val received = ExamList.read(raw)
            message = when {
                received == null || received.term != term -> "没有读到这个学期的有效记录，请重试。"
                received.items.isEmpty() && result != null -> "教务系统本次返回空记录，下方保留上次结果。"
                received.items.isEmpty() -> "这个学期暂时没有考试安排。"
                else -> {
                    fresh = received
                    repo.edit { it[Prefs.examTerm(term)] = raw }
                    null
                }
            }
            browsing = false
        }, CampusQuery(term))
        return
    }
    if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text("清除本学期考试缓存？") },
        text = { Text("仅移除本机的${term.label}考试记录，可重新向学校查询。") },
        confirmButton = {
            TextButton({
                repo.edit { it.remove(Prefs.examTerm(term)) }
                fresh = null
                clear = false
                message = null
            }) { Text("清除") }
        },
        dismissButton = { TextButton({ clear = false }) { Text("取消") } })
    key(term) {
        Page("考试安排", back) {
            TermControl(term) { year = it.year; semester = it.semester }
            Spacer(Modifier.height(4.dp))
            ActionButton(if (result == null) "查询考试安排" else "刷新考试安排", Icons.Rounded.Sync) { browsing = true }
            message?.let { Hint(it, Modifier.padding(top = 12.dp, bottom = 4.dp)) }
            if (result == null && message == null) {
                Spacer(Modifier.height(12.dp))
                Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.EventNote, null, Modifier.size(36.dp))
                        Text("考试倒计时", style = MaterialTheme.typography.titleLarge)
                        Text("查询后可在这里查看本学期全部考试、考场和座号。各学期分别缓存，离线也能看。",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else if (result != null) {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("共 ${result.items.size} 场", style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text("${campusStamp(result.updated)} 更新 · 北京时间", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                ExamCards(result, now)
                TextButton({ clear = true }, Modifier.align(Alignment.CenterHorizontally)) { Text("清除本学期缓存") }
            }
        }
    }
}

@Composable
internal fun ColumnScope.ExamCards(saved: ExamList, now: LocalDateTime) {
    val next = saved.next(now)
    val colors = MaterialTheme.colorScheme
    if (next != null) {
        Surface(shape = RoundedCornerShape(28.dp), color = colors.primaryContainer) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Timer, null, Modifier.size(20.dp))
                    Text(if (now < next.start) "距离下一场考试" else "当前考试", style = MaterialTheme.typography.labelLarge)
                }
                Text(next.countdown(now), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                HorizontalDivider(color = colors.onPrimaryContainer.copy(alpha = .18f))
                ExamDetail(next)
            }
        }
    }
    val upcoming = saved.items.filter { it !== next && it.start != null && !it.finished(now) }
    val unknown = saved.items.filter { it.start == null }
    val past = saved.items.filter { it.finished(now) }.reversed()
    for ((label, list) in listOf("待考" to upcoming, "时间待定" to unknown, "已结束" to past)) {
        if (list.isEmpty()) continue
        SectionTitle("$label · ${list.size}")
        list.forEachIndexed { index, exam ->
            Surface(shape = groupShape(index, list.size), color = colors.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!exam.finished(now)) Text(exam.countdown(now), color = colors.primary,
                        style = MaterialTheme.typography.labelLarge)
                    ExamDetail(exam)
                }
            }
        }
    }
}

@Composable
private fun ExamDetail(exam: Exam) {
    Text(exam.course, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    val start = exam.start
    val time = if (start == null) exam.time.ifBlank { "时间待定" }
        else "${start.toLocalDate().shortDate} 周${start.toLocalDate().dayLabel}  ${start.toLocalTime()}–${exam.end?.toLocalTime()}"
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Schedule, null, Modifier.size(18.dp))
        Text(time, style = MaterialTheme.typography.bodyMedium)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Place, null, Modifier.size(18.dp))
        Text(listOfNotNull(exam.campus.takeIf(String::isNotBlank), exam.place.ifBlank { "考场待定" },
            exam.seat.takeIf(String::isNotBlank)?.let { "$it 号座" }).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium)
    }
    if (exam.note.isNotBlank()) Text(exam.note, style = MaterialTheme.typography.bodySmall)
}
