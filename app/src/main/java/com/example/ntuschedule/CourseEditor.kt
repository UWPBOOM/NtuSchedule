package com.example.ntuschedule

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

private val weekSelectionSaver = Saver<Set<Int>, IntArray>(save = { it.toIntArray() }, restore = { it.toSet() })

@Composable
fun CourseEditor(original: Course?, date: LocalDate, close: () -> Unit) {
    val data = LocalSchedule.current
    val repo = LocalRepo.current
    val calendar = data.calendar
    var title by rememberSaveable { mutableStateOf(original?.title.orEmpty()) }
    var teacher by rememberSaveable { mutableStateOf(original?.teacher.orEmpty()) }
    var room by rememberSaveable { mutableStateOf(original?.room.orEmpty()) }
    var day by rememberSaveable { mutableIntStateOf(original?.dayOfWeek?.coerceIn(1, 7) ?: date.dayOfWeek.value) }
    var from by rememberSaveable { mutableIntStateOf(original?.startPeriod?.coerceIn(1, PERIODS) ?: 1) }
    var to by rememberSaveable { mutableIntStateOf(original?.endPeriod?.coerceIn(from, PERIODS) ?: 2) }
    var practice by rememberSaveable { mutableStateOf(original?.unscheduled == true) }
    var color by rememberSaveable { mutableIntStateOf((original?.colorIndex ?: calendar.courses.distinctBy { it.name }.size).mod(7)) }
    val available = (1..calendar.term.weeks).toSet()
    var weeks by rememberSaveable(stateSaver = weekSelectionSaver) {
        mutableStateOf(original?.weekNumbers()?.toSet().orEmpty())
    }
    var delete by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Sheet(close) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SheetTitle(if (original == null) "手动添加课程" else "编辑课程")
            Spacer(Modifier.weight(1f))
            if (original != null) IconButton(onClick = { delete = true }) {
                Icon(Icons.Rounded.DeleteOutline, "删除课程", tint = colors.error)
            }
        }
        EditorField(title, "课程名称", Modifier.fillMaxWidth()) { title = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditorField(room, "教室", Modifier.weight(1f)) { room = it }
            EditorField(teacher, "教师", Modifier.weight(1f)) { teacher = it }
        }
        SubjectColors(color) { color = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("待定时间的实践课", Modifier.weight(1f))
            Switch(practice, onCheckedChange = { practice = it })
        }
        if (!practice) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { i ->
                    Choice("一二三四五六日"[i].toString(), day == i + 1, Modifier.weight(1f)) { day = i + 1 }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                PeriodMenu(from, 1, Modifier.weight(1f)) { from = it; to = maxOf(to, it) }
                Text("至")
                PeriodMenu(to, from, Modifier.weight(1f)) { to = it }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("上课周次", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { weeks = if (weeks == available) emptySet() else available }) {
                Text(if (weeks == available) "清空" else "全选")
            }
            TextButton(onClick = { weeks = available.filter { it % 2 == 1 }.toSet() }) { Text("单周") }
            TextButton(onClick = { weeks = available.filter { it % 2 == 0 }.toSet() }) { Text("双周") }
        }
        available.chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { i ->
                    Choice(i.toString(), i in weeks, Modifier.weight(1f)) { weeks = if (i in weeks) weeks - i else weeks + i }
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        ActionButton("保存课程", Icons.Rounded.Check, title.isNotBlank() && weeks.isNotEmpty()) {
            val course = Course(
                id = original?.id ?: 0, profileId = data.current.id, name = title.trim(),
                teacher = teacher.trim().ifEmpty { "未知教师" }, room = room.trim().ifEmpty { "未排地点" },
                dayOfWeek = if (practice) 0 else day, startPeriod = if (practice) 0 else from,
                endPeriod = if (practice) 0 else to, weeks = weeks.sorted().joinToString(","), colorIndex = color,
                source = original?.sourceForEdit() ?: MANUAL
            )
            repo.write { if (original == null) repo.dao.insertCourses(listOf(course)) else repo.dao.update(course) }
            close()
        }
    }
    if (delete && original != null) {
        val canIgnore = original.source != MANUAL
        var ignore by rememberSaveable { mutableStateOf(canIgnore) }
        AlertDialog(onDismissRequest = { delete = false }, title = { Text("删除这门课程？") },
            text = {
                Column {
                    Text("将从所有上课周次移除「${original.title}」。")
                    if (canIgnore) {
                        Row(Modifier.fillMaxWidth().toggleable(ignore, role = Role.Checkbox, onValueChange = { ignore = it })
                            .heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(ignore, null)
                            Spacer(Modifier.width(8.dp))
                            Text("本学期忽略这条记录")
                        }
                        Hint(if (ignore) "智能更新时跳过这条记录。可在课表设置中取消忽略。"
                            else "仅从本地删除，下次导入时可能重新出现。")
                    }
                }
            },
            confirmButton = { TextButton({
                val hide = canIgnore && ignore
                repo.write {
                    if (hide) repo.dao.ignore(original, calendar.term.start.pickerMillis())
                    else repo.dao.remove(original)
                }
                close()
            }) { Text("删除", color = colors.error) } },
            dismissButton = { TextButton({ delete = false }) { Text("取消") } })
    }
}

@Composable
private fun PeriodMenu(period: Int, first: Int, modifier: Modifier, select: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        FilledTonalButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("第 $period 节")
            Icon(Icons.Rounded.ArrowDropDown, null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (i in first..PERIODS) DropdownMenuItem(text = { Text("第 $i 节") },
                onClick = { select(i); expanded = false })
        }
    }
}

@Composable
fun EditorField(value: String, label: String, modifier: Modifier, change: (String) -> Unit) {
    OutlinedTextField(value, { change(it.take(80)) }, label = { Text(label) }, singleLine = true,
        shape = RoundedCornerShape(18.dp), modifier = modifier)
}

@Composable
private fun Choice(text: String, on: Boolean, modifier: Modifier, click: () -> Unit) {
    Surface(onClick = click, modifier = modifier.semantics { selected = on },
        color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(if (on) 14.dp else 24.dp)) {
        Box(Modifier.heightIn(min = 38.dp), contentAlignment = Alignment.Center) {
            Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun ConfirmDelete(title: String, text: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = confirm) { Text("删除", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}
