package com.example.ntuschedule

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
fun CalendarDialog(
    title: String, initial: LocalDate, mondayOnly: Boolean = false,
    allowed: (LocalDate) -> Boolean = { true }, close: () -> Unit, confirm: (LocalDate) -> Unit
) {
    val dates = remember { object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long): Boolean {
            val d = utcTimeMillis.pickerDate()
            return (!mondayOnly || d.dayOfWeek.value == 1) && allowed(d)
        }
    } }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.pickerMillis().takeIf { dates.isSelectableDate(it) },
        initialDisplayedMonthMillis = initial.pickerMillis(),
        selectableDates = dates
    )
    DatePickerDialog(onDismissRequest = close, confirmButton = {
        TextButton(enabled = state.selectedDateMillis?.let { dates.isSelectableDate(it) } == true, onClick = {
            state.selectedDateMillis?.let { confirm(it.pickerDate()) }
        }) { Text("确定") }
    }, dismissButton = { TextButton(onClick = close) { Text("取消") } }) {
        DatePicker(state, title = { Text(title, Modifier.padding(start = 24.dp, top = 16.dp)) })
    }
}

@Composable
fun ProfilesSheet(close: () -> Unit, manage: (String) -> Unit) {
    val data = LocalSchedule.current
    val repo = LocalRepo.current
    var create by remember { mutableStateOf(false) }
    Sheet(close) {
        SheetTitle("我的课表")
        data.profiles.forEachIndexed { i, profile ->
            val active = profile == data.current
            val count = data.all.filter { it.profileId == profile.id }.distinctBy { it.name }.size
            SettingRow(if (active) Icons.Rounded.CheckCircle else Icons.Rounded.CalendarMonth,
                profile.name, "$count 门课程", i, data.profiles.size, active, onClick = {
                    repo.edit { it[Prefs.selected] = profile.id }
                    close()
                }) {
                IconButton(onClick = { manage(profile.id) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Tune, "设置${profile.name}")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        ActionButton("新建课表", Icons.Rounded.Add) { create = true }
    }
    if (create) NameDialog(null, { create = false }) { repo.newProfile(it); close() }
}

@Composable
private fun NameDialog(original: String?, dismiss: () -> Unit, save: (String) -> Unit) {
    var name by remember { mutableStateOf(original.orEmpty()) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (original == null) "新建课表" else "重命名") },
        text = { EditorField(name, "课表名称", Modifier.fillMaxWidth()) { name = it.take(30) } },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { save(name.trim()) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}

private enum class ProfileAction { RENAME, DELETE, DATE, FROM, TO, REVIEW }

@Composable
fun ProfileSettingsScreen(id: String, back: () -> Unit, layout: () -> Unit, bells: () -> Unit) {
    val repo = LocalRepo.current
    val data = LocalSchedule.current
    val profile = data.profiles.find { it.id == id } ?: return
    val moves = data.moves(id)
    val calendar = remember(data, id) { data.calendar(id) }
    val term = calendar.term
    var action by remember { mutableStateOf<ProfileAction?>(null) }
    var from by remember { mutableStateOf(term.clamp(LocalDate.now())) }
    var to by remember { mutableStateOf(from) }
    val custom = data.customStart(id) != null
    fun dismiss() { action = null }
    fun saveMoves(list: List<ScheduleAdjustment>) = repo.edit { it[Prefs.movesFor(id)] = list.toJson() }
    Page("课表设置", back) {
        SettingRow(Icons.Rounded.Edit, profile.name, "重命名", onClick = { action = ProfileAction.RENAME })
        SettingRow(Icons.Rounded.GridView, "独立格子样式", if (data.layoutFor(id) == null) "跟随全局设置" else "使用本课表的样式",
            onClick = layout)
        SettingRow(Icons.Rounded.Schedule, "作息时间", data.bellsFor(id).description, onClick = bells)
        SectionTitle("学期")
        SettingRow(Icons.Rounded.Event, "第一周的周一", "${term.start} · " + if (custom) "独立设置" else "跟随默认日期",
            onClick = { action = ProfileAction.DATE })
        if (custom) TextButton(onClick = { repo.write { repo.dao.setStart(id, null) } }) { Text("恢复默认开学日期") }
        ScheduleHistoryRows(profile, term.start)
        SectionTitle("调休")
        Hint("将某天的全部课程移到另一天。目标日期已有的课程会保留。", Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        moves.forEachIndexed { i, move ->
            val outside = move.fromDate !in term || move.toDate !in term
            SettingRow(Icons.Rounded.SwapHoriz, "${move.fromDate} → ${move.toDate}",
                if (outside) "超出当前学期，暂未生效" else "", i, moves.size, onClick = {}) {
                IconButton(onClick = { saveMoves(moves.filterIndexed { j, _ -> i != j }) }) {
                    Icon(Icons.Rounded.Close, "撤销调休")
                }
            }
        }
        FilledTonalButton(onClick = {
            from = (0 until term.weeks * 7).map { term.start.plusDays(it.toLong()) }
                .filter { calendar[it].isNotEmpty() }.minByOrNull { kotlin.math.abs(it.toEpochDay() - LocalDate.now().toEpochDay()) }
                ?: term.start
            action = ProfileAction.FROM
        }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shapes = ButtonDefaults.shapes(),
            enabled = calendar.courses.any { !it.unscheduled }) {
            Icon(Icons.Rounded.Add, null)
            Text("添加调休")
        }
        if (data.profiles.size > 1) TextButton(onClick = { action = ProfileAction.DELETE },
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 24.dp)) {
            Text("删除课表", color = MaterialTheme.colorScheme.error)
        }
    }
    key(action) {
        when (action) {
            ProfileAction.RENAME -> NameDialog(profile.name, ::dismiss) { name ->
                repo.write { repo.dao.rename(id, name) }
                dismiss()
            }
            ProfileAction.DELETE -> ConfirmDelete("删除课表？", "将删除「${profile.name}」内的课程、调休、忽略和更新记录。", ::dismiss) {
                repo.deleteProfile(id)
                back()
            }
            ProfileAction.DATE -> CalendarDialog("第一周的周一", term.start, mondayOnly = true, close = ::dismiss) { day ->
                repo.write { repo.dao.setStart(id, day.pickerMillis()) }
                dismiss()
            }
            ProfileAction.FROM -> CalendarDialog("选择原上课日期", from,
                allowed = { it in term && calendar[it].isNotEmpty() }, close = ::dismiss) {
                from = it
                action = ProfileAction.TO
            }
            ProfileAction.TO -> CalendarDialog("移到哪一天？", from, allowed = { it in term && it != from }, close = ::dismiss) {
                to = it
                action = ProfileAction.REVIEW
            }
            ProfileAction.REVIEW -> AlertDialog(onDismissRequest = ::dismiss,
                title = { Text("确认调休") },
                text = { Text("${from.shortDate} → ${to.shortDate}\n\n${calendar[from].joinToString("、") { it.title }}" +
                    if (calendar[to].isNotEmpty()) "\n\n目标日期已有 ${calendar[to].size} 门课，会一并保留。" else "") },
                confirmButton = { TextButton(onClick = { saveMoves(moves + ScheduleAdjustment(from, to)); dismiss() }) { Text("确认移动") } },
                dismissButton = { TextButton(onClick = ::dismiss) { Text("取消") } })
            null -> Unit
        }
    }
}
