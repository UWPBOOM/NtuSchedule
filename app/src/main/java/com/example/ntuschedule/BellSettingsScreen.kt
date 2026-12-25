package com.example.ntuschedule

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@Composable
fun BellSettingsScreen(id: String, back: () -> Unit) {
    val repo = LocalRepo.current
    val data = LocalSchedule.current
    val name = data.profiles.firstOrNull { it.id == id }?.name ?: return
    val today = rememberScheduleClock().toLocalDate()
    var encoded by rememberSaveable(id) { mutableStateOf(data.bellsFor(id).encode()) }
    val value = remember(encoded) { BellSchedule.read(encoded) }
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    var reset by remember { mutableStateOf(false) }
    fun save(next: BellSchedule) {
        if (!next.valid) return
        val nextEncoded = next.encode()
        encoded = nextEncoded
        repo.edit { it[Prefs.bellsFor(id)] = nextEncoded }
    }
    Page("作息时间", back) {
        Hint("仅应用于「$name」", Modifier.padding(start = 8.dp, bottom = 8.dp))
        ChoiceRow(ClockMode.entries.map { it.label }, value.mode.ordinal) {
            save(value.withMode(ClockMode.entries[it], today))
        }
        Hint(when (value.mode) {
            ClockMode.AUTO -> "5 至 9 月使用夏令时，其余月份使用冬令时。以下为今天的作息。"
            ClockMode.CUSTOM -> "点时间可修改上下课时间。每节课应在同一天内结束，节次之间不能重叠。"
            else -> "全年使用这套时间。选择「自定」可以逐节修改。"
        }, Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
        val colors = MaterialTheme.colorScheme
        for (i in 1..PERIODS) {
            if (i == 1 || i == 6 || i == 10) SectionTitle(when (i) { 1 -> "上午"; 6 -> "下午"; else -> "晚上" })
            val p = value.period(today, i)
            val range = when { i <= 5 -> 1..5; i <= 9 -> 6..9; else -> 10..12 }
            Row(Modifier.fillMaxWidth().background(colors.surfaceContainerLowest, groupShape(i - range.first, range.count()))
                .padding(horizontal = 16.dp, vertical = 5.dp).heightIn(min = 47.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("第 $i 节", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                if (value.mode == ClockMode.CUSTOM) {
                    FilledTonalButton(onClick = { editing = (i - 1) * 2 }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(p.start.toString()) }
                    Text("–")
                    FilledTonalButton(onClick = { editing = (i - 1) * 2 + 1 }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(p.end.toString()) }
                } else Text("${p.start}  –  ${p.end}", fontSize = 16.sp, color = colors.onSurfaceVariant)
            }
        }
        if (value.custom.isNotEmpty()) TextButton(onClick = { reset = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("重置自定义作息")
        }
    }
    if (editing >= 0 && value.mode == ClockMode.CUSTOM) {
        val index = editing / 2
        val isStart = editing % 2 == 0
        val current = value.custom[index]
        val initial = if (isStart) current.start else current.end
        val state = rememberTimePickerState(initial / 60, initial % 60, is24Hour = true)
        val minutes = state.hour * 60 + state.minute
        val slots = value.custom.toMutableList()
        slots[index] = if (isStart) current.copy(start = minutes) else current.copy(end = minutes)
        val next = value.copy(custom = slots)
        TimePickerDialog(onDismissRequest = { editing = -1 }, confirmButton = {
            TextButton(enabled = next.valid, onClick = { save(next); editing = -1 }) { Text("确定") }
        }, title = { Text("第 ${index + 1} 节 · " + if (isStart) "上课时间" else "下课时间",
                modifier = Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.titleMedium) },
            dismissButton = { TextButton(onClick = { editing = -1 }) { Text("取消") } }) {
            TimeInput(state)
            if (!next.valid) Text("请检查节次顺序和时间重叠。", color = MaterialTheme.colorScheme.error)
        }
    }
    if (reset) AlertDialog(onDismissRequest = { reset = false }, title = { Text("重置自定义作息？") },
        text = { Text("将清除自定时间，恢复按月份自动切换。") },
        confirmButton = { TextButton(onClick = { save(BellSchedule()); reset = false }) { Text("恢复默认") } },
        dismissButton = { TextButton(onClick = { reset = false }) { Text("取消") } })
}
