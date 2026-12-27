package com.example.ntuschedule

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val stamp = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")

@Composable
internal fun ScheduleHistoryRows(profile: ScheduleProfile, monday: LocalDate) {
    val dao = LocalRepo.current.dao
    val id = profile.id
    val term = AcademicTerm.at(monday)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun commit(message: String, update: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                update()
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, "操作未完成，请刷新课表后重试", Toast.LENGTH_LONG).show()
            } finally { busy = false }
        }
    }
    val history by remember(dao, id) { dao.history(id) }.collectAsStateWithLifecycle(emptyList())
    val ignored by remember(dao, id, term) {
        dao.ignored(id, term.year, term.semester)
    }.collectAsStateWithLifecycle(emptyList())
    var showHistory by rememberSaveable(id) { mutableStateOf(false) }
    var showIgnored by rememberSaveable(id) { mutableStateOf(false) }
    var selected by remember { mutableStateOf<ScheduleSnapshot?>(null) }
    var clear by remember { mutableStateOf(false) }
    SectionTitle("课表更新")
    SettingRow(Icons.Rounded.History, "更新记录", if (history.isEmpty()) "自动保留最近 3 次更新前的课表"
        else "已保存 ${history.size} 次 · 可恢复到更新前", 0, 2, onClick = { showHistory = true })
    SettingRow(Icons.Rounded.VisibilityOff, "本学期已忽略", "${ignored.size} 条记录 · 智能更新时不再导入", 1, 2,
        onClick = { showIgnored = true })
    if (showHistory) Sheet({ if (!busy) showHistory = false }) {
        SheetTitle("更新记录")
        Hint("「${profile.name}」仅在本机保留最近 3 次更新、覆盖或恢复前的课表。")
        if (history.isEmpty()) Text("暂无更新记录", Modifier.padding(vertical = 20.dp))
        history.forEachIndexed { i, entry ->
            val action = when {
                entry.restored -> "恢复前"
                entry.overwrite -> "覆盖前"
                else -> "更新前"
            }
            val time = Instant.ofEpochMilli(entry.createdAt).atZone(ZoneId.systemDefault()).format(stamp)
            SettingRow(Icons.Rounded.Restore, "$time · $action",
                "${entry.courseCount} 条课程 · ${entry.ignoredCount} 条忽略记录", i, history.size,
                onClick = { if (!busy) selected = entry }) {
                Text("恢复", color = MaterialTheme.colorScheme.primary)
            }
        }
        if (history.isNotEmpty()) TextButton({ clear = true }, enabled = !busy,
            modifier = Modifier.align(Alignment.End)) { Text("清空记录", color = MaterialTheme.colorScheme.error) }
    }
    selected?.let { entry ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text("恢复这份课表？") },
            text = { Text("将恢复「${profile.name}」的 ${entry.courseCount} 条课程、开学日期和忽略记录。当前课表会先自动备份，调休和外观设置保持不变。") },
            confirmButton = { TextButton({
                selected = null
                commit("已恢复课表") {
                    dao.restoreSnapshot(id, entry.id, monday.pickerMillis())
                    showHistory = false
                }
            }, enabled = !busy) { Text("确认恢复") } },
            dismissButton = { TextButton({ selected = null }) { Text("取消") } })
    }
    if (clear) ConfirmDelete("清空更新记录？", "仅删除「${profile.name}」的本地更新记录，当前课程不受影响。此操作无法撤销。",
        { clear = false }) {
        clear = false
        commit("更新记录已清空") { dao.clearHistory(id) }
    }
    if (showIgnored) Sheet({ showIgnored = false }) {
        SheetTitle("本学期已忽略")
        Hint("${term.yearLabel} 学年 · ${term.semesterLabel}。取消忽略后，重新查询或导入完整课表即可恢复课程。")
        if (ignored.isEmpty()) Text("暂无忽略记录", Modifier.padding(vertical = 20.dp))
        ignored.forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(row.course.title, style = MaterialTheme.typography.titleMedium)
                    Hint(row.course.summary())
                }
                TextButton({ commit("已取消忽略，请重新导入课表") { dao.unignore(id, row.id) } },
                    enabled = !busy) { Text("取消忽略") }
            }
        }
    }
}
