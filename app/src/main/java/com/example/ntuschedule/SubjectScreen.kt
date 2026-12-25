package com.example.ntuschedule

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ntuschedule.ui.theme.ink
import java.time.LocalDate

@Composable
fun SubjectScreen(back: () -> Unit) {
    val data = LocalSchedule.current
    val courses = remember(data) { data.calendar.courses.groupBy(Course::name) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    Page("课程简称与配色", back) {
        Hint("只更改「${data.current.name}」。简称显示在周表格子里，日程、详情和导入仍使用全名。", Modifier.padding(10.dp))
        if (courses.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                CalendarArt(Modifier.size(128.dp))
                Text("还没有课程", style = MaterialTheme.typography.titleLarge)
                Hint("导入或手动添加课程后，就能在这里设置。", Modifier.padding(top = 10.dp))
            }
        }
        courses.entries.forEachIndexed { index, (name, group) ->
            val course = group.first()
            val label = data.shortNames[name] ?: "显示全名"
            SettingRow(Icons.Rounded.Class, course.title, "$label · ${group.size} 条记录", index, courses.size,
                onClick = { selected = name }) {
                val swatch = ink(course.colorIndex, data.palette)
                Box(Modifier.size(34.dp).background(swatch.paper, CircleShape), contentAlignment = Alignment.Center) {
                    SubjectMark(course.colorIndex, swatch, Modifier.size(20.dp))
                }
                Icon(Icons.Rounded.ChevronRight, null)
            }
        }
    }
    courses[selected]?.firstOrNull()?.let { course ->
        SubjectSheet(course) { selected = null }
    }
}

@Composable
fun SubjectSheet(course: Course, close: () -> Unit) {
    val data = LocalSchedule.current
    val repo = LocalRepo.current
    var label by rememberSaveable(course.name) { mutableStateOf(data.shortNames[course.name].orEmpty()) }
    var newColor by rememberSaveable(course.name) { mutableStateOf<Int?>(null) }
    val color = newColor ?: course.colorIndex.mod(7)
    val sample = course.copy(colorIndex = color)
    Sheet(close) {
        SheetTitle("课程简称与配色")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            GridCard(ConflictGroup(sample, listOf(sample)), LocalDate.now(), data.grid,
                Modifier.width(66.dp).height(if (data.grid.autoHeight) 116.dp else (data.grid.height * 2).dp),
                displayName = label.trim().ifEmpty { course.title })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(course.title, fontWeight = FontWeight.SemiBold)
                EditorField(label, "周表简称", Modifier.fillMaxWidth()) { label = it.take(24) }
                Hint("留空使用全名")
            }
        }
        SectionTitle("课程颜色")
        SubjectColors(color) { newColor = it }
        Hint("应用到「${data.current.name}」中所有同名课程。修改简称不会改变教务系统中的课程名。", Modifier.padding(8.dp))
        ActionButton("完成", Icons.Rounded.Done) {
            repo.changeSubject(course, label, newColor)
            close()
        }
    }
}

@Composable
internal fun SubjectColors(selectedColor: Int, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        repeat(7) { i ->
            val swatch = ink(i, LocalSchedule.current.palette)
            Box(Modifier.weight(1f).height(48.dp).clip(CircleShape).clickable { change(i) }
                .semantics { selected = selectedColor == i; contentDescription = "颜色 ${i + 1}" },
                contentAlignment = Alignment.Center) {
                Box(Modifier.padding(horizontal = 2.dp).size(35.dp).background(swatch.paper, CircleShape),
                    contentAlignment = Alignment.Center) {
                    if (selectedColor == i) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = swatch.text)
                }
            }
        }
    }
}
