package com.example.ntuschedule

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.LocalDate
import kotlinx.coroutines.*

internal class TransferState : ViewModel() {
    var archive by mutableStateOf<ScheduleBackup?>(null)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var restored by mutableStateOf(false)

    fun run(failure: String, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = failure }
            finally { busy = false }
        }
    }
}

@Composable
fun BackupScreen(back: () -> Unit) {
    val data = LocalSchedule.current
    val repo = LocalRepo.current
    val context = LocalContext.current.applicationContext
    val state = viewModel<TransferState>()
    val export = rememberScheduleExport(state)
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) state.run("无法识别此备份，请选择 NTU 课程表导出的 JSON 文件（不超过 4 MB）。教务文件请从首页导入。") {
            state.archive = withContext(Dispatchers.IO) { ScheduleBackup.read(readLocalFile(context, uri)) }
        }
    }
    LaunchedEffect(state.restored) {
        if (state.restored) {
            Toast.makeText(context, "已从备份新建课表", Toast.LENGTH_SHORT).show()
            back()
        }
    }
    Page("课表备份与恢复", back) {
        val colors = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth().background(colors.primaryContainer, RoundedCornerShape(28.dp)).padding(18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(data.current.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${data.calendar.courses.size} 条课程记录 · ${data.moves(data.current.id).size} 条调休")
                Text("第一周从 ${data.calendar.term.start} 开始", style = MaterialTheme.typography.bodyMedium)
            }
            CalendarArt(Modifier.size(82.dp))
        }
        SectionTitle("导出当前课表")
        Hint("备份包含课程、简称、作息、日期、调休和布局，还会保留主题色、日程卡片和命名预设。账号、密码、登录状态、考试缓存、宿舍电量和壁纸不写入备份。", Modifier.padding(10.dp))
        Hint("JSON 文件中含有上课时间、地点和教师姓名，请存放在私密位置。", Modifier.padding(10.dp))
        ActionButton("选择备份位置", Icons.Rounded.SaveAlt, !state.busy, export)
        SectionTitle("恢复到新课表")
        Hint("选择备份后可以核对内容、修改名称，再创建一份独立课表。现有课程会保留。", Modifier.padding(10.dp))
        FilledTonalButton(onClick = { load.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Restore, null)
            Spacer(Modifier.width(8.dp))
            Text("打开备份文件")
        }
        if (state.busy) LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
    }

    state.archive?.let { archive ->
        var name by rememberSaveable { mutableStateOf(archive.name.take(25) + " · 副本") }
        var applyAppearance by rememberSaveable { mutableStateOf(false) }
        Sheet({ if (!state.busy) state.archive = null }) {
            SheetTitle("从备份新建课表")
            Text("${archive.courses.size} 条记录 · ${archive.moves.size} 条调休", style = MaterialTheme.typography.titleLarge)
            Hint("${archive.name} · ${archive.start} 开学\n${archive.bells.description} · 独立格子样式")
            Spacer(Modifier.height(6.dp))
            EditorField(name, "新课表名称", Modifier.fillMaxWidth()) { name = it.take(30) }
            ToggleOption("同时应用全局外观", applyAppearance,
                "替换主题色、课程配色和日程卡片样式，合并 ${archive.presets.items.size} 套预设。同名预设保留本机版本。") {
                applyAppearance = it
            }
            val duplicate = data.profiles.any { it.name == name.trim() }
            if (duplicate) Hint("已有同名课表，请换个名称。", Modifier.padding(8.dp))
            ActionButton("确认新建", Icons.Rounded.Add, name.isNotBlank() && !duplicate && !state.busy) {
                state.run("未能恢复备份，请检查可用存储空间后重试。") {
                    repo.restore(archive, name, applyAppearance)
                    state.archive = null
                    state.restored = true
                }
            }
        }
    }
    TransferError(state)
}

@Composable
internal fun TransferError(state: TransferState) {
    state.message?.let { message ->
        AlertDialog(onDismissRequest = { state.message = null }, title = { Text("操作未完成") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { state.message = null }) { Text("知道了") } })
    }
}

@Composable
internal fun rememberScheduleExport(
    state: TransferState, data: ScheduleData = LocalSchedule.current, onSaved: () -> Unit = {}
): () -> Unit {
    val context = LocalContext.current.applicationContext
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) state.run("备份未完成，请确认文件位置可写、空间充足。") {
            withContext(Dispatchers.IO) {
                require(uri.scheme == "content")
                val bytes = ScheduleBackup.from(data).encode().toByteArray()
                checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            }
            Toast.makeText(context, "课表备份已保存", Toast.LENGTH_SHORT).show()
            onSaved()
        }
    }
    return {
        if (!state.busy) try {
            export.launch("NtuSchedule-${LocalDate.now()}.json")
        } catch (_: android.content.ActivityNotFoundException) {
            state.message = "系统文件选择器不可用，请启用后重试。"
        }
    }
}
