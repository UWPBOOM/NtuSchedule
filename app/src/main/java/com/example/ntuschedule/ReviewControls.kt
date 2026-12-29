package com.example.ntuschedule

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun OverwriteDialog(
    name: String, currentCount: Int, review: ImportReview, busy: Boolean, dismiss: () -> Unit, confirm: (OverwriteReview) -> Unit
) {
    var keepManual by remember(review) { mutableStateOf(false) }
    val selected = if (keepManual) requireNotNull(review.keepingManual) else review.overwrite
    AlertDialog(onDismissRequest = dismiss, title = { Text("覆盖当前课表？") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                review.loss?.let { Text(it.summary, color = MaterialTheme.colorScheme.error) }
                Text("「$name」现有 $currentCount 条，覆盖后共 ${selected.count} 条。")
                review.keepingManual?.let { option ->
                    ToggleOption("保留手动课程", keepManual, "共 ${option.manualCount} 条，沿用原配色") { keepManual = it }
                }
                Text(if (keepManual) "已导入课程的个人修改会被覆盖。与手动课程完全相同的安排只保留一份。"
                    else "当前课表将全部替换，手动添加或修改的课程也会被覆盖。")
                if (review.ignored.isNotEmpty()) Text("覆盖会清空本学期的忽略记录，并导入全部课程。")
                Hint("覆盖前将自动备份，可在课表设置中恢复。")
                ConflictWarning(selected.conflicts)
            }
        },
        confirmButton = {
            TextButton(onClick = { confirm(selected) }, enabled = !busy) {
                Text("确认覆盖", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}

@Composable
internal fun LossWarning(loss: ScheduleLoss, review: MergeReview, local: Boolean, busy: Boolean, retry: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = colors.errorContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("检测到课表数据异常", style = MaterialTheme.typography.titleMedium)
            Text(loss.summary, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth().toggleable(review.protect, enabled = !busy, role = Role.Switch) {
                if (it) review.protect = true else confirm = true
            }, verticalAlignment = Alignment.CenterVertically) {
                Text("保留缺失课程", Modifier.weight(1f))
                Switch(review.protect, null)
            }
            Text(if (review.protect) "智能更新会保留本次未查到的课程和缺失周次。"
                else "已允许移除缺失课程，请在详情里仔细核对。", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = retry, enabled = !busy) { Text(if (local) "重新选择文件" else "重新查询") }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("允许移除缺失课程？") },
        text = { Text("如果本次数据不完整，原有安排可能被移除。请先核对学期和完整课表。") },
        confirmButton = { TextButton({
            review.protect = false
            confirm = false
        }) { Text("允许移除", color = colors.error) } },
        dismissButton = { TextButton({ confirm = false }) { Text("继续保留") } })
}

@Composable
internal fun MatchReview(plan: ScheduleMerge, review: MergeReview, busy: Boolean) {
    if (plan.ambiguities.isEmpty()) return
    val picks = review.pairs()
    val left = plan.ambiguities.count { picks[it.previous.id] == null }
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(if (plan.needsChoice) "同名课程需要核对" else "已核对同名课程", style = MaterialTheme.typography.titleMedium)
            Text(if (left > 0) "还有 $left 条旧记录无法自动对应，请选择新安排。"
                else "已选择 ${plan.ambiguities.size} 条对应关系，可重新选择。", style = MaterialTheme.typography.bodyMedium)
            TextButton({ review.matching = true }, enabled = !busy) { Text("选择对应课程") }
        }
    }
    if (review.matching) {
        val options = remember(plan) { plan.ambiguities }
        var draft by rememberSaveable { mutableStateOf(review.choices) }
        val selected = draft.toPairs()
        AlertDialog(onDismissRequest = { review.matching = false }, title = { Text("核对同名课程") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { choice ->
                        val old = choice.previous
                        item {
                            Text("原课程 · ${old.title}", style = MaterialTheme.typography.titleMedium)
                            Text(old.summary(), style = MaterialTheme.typography.bodyMedium)
                        }
                        val rows = choice.candidates.entries.toList()
                        items(rows.size + 1) { i ->
                            val next = rows.getOrNull(i)
                            val id = next?.key ?: -1
                            val taken = id >= 0 && selected.any { (k, v) -> k != old.id && v == id }
                            val active = selected[old.id] == id
                            Row(Modifier.fillMaxWidth().selectable(active, role = Role.RadioButton) {
                                val remaining = selected.filterValues { it != id || id < 0 }
                                draft = (remaining + (old.id to id)).flatMap { listOf(it.key, it.value) }.toIntArray()
                            }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(active, null)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(next?.value?.summary() ?: "不关联，按取消和新增处理",
                                        style = MaterialTheme.typography.bodyMedium)
                                    if (taken) Hint("已分配，选择后将解除原对应")
                                }
                            }
                        }
                        item { HorizontalDivider(Modifier.padding(vertical = 6.dp)) }
                    }
                }
            },
            confirmButton = { TextButton({
                review.choices = draft
                review.matching = false
                review.selected = intArrayOf()
            }, enabled = options.all { selected.containsKey(it.previous.id) }) { Text("应用选择") } },
            dismissButton = { TextButton({ review.matching = false }) { Text("取消") } })
    }
}

internal fun IntArray.toPairs() = toList().chunked(2).associate { it.first() to it.last() }

@Composable
internal fun ConflictWarning(conflicts: List<ScheduleConflict>) {
    if (conflicts.isEmpty()) return
    var show by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), color = colors.errorContainer, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(if (conflicts.size >= 100) "新增时间冲突 · 前 100 组" else "新增时间冲突 · ${conflicts.size} 组", style = MaterialTheme.typography.titleMedium)
            Text(conflicts.first().summary, style = MaterialTheme.typography.bodyMedium)
            Text("更新后两门课都会保留。", style = MaterialTheme.typography.bodySmall)
            if (conflicts.size > 1) TextButton({ show = true }) { Text("查看冲突") }
        }
    }
    if (show) AlertDialog(onDismissRequest = { show = false },
        title = { Text(if (conflicts.size == 100) "时间冲突 · 前 100 组" else "新增时间冲突") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(conflicts) { item -> Text(item.summary) }
            }
        },
        confirmButton = { TextButton({ show = false }) { Text("知道了") } })
}
