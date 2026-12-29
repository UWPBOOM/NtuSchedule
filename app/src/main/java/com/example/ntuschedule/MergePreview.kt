package com.example.ntuschedule

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun Course.summary(): String {
    val time = if (unscheduled) "实践课 · 时间待定" else "周${"一二三四五六日"[dayOfWeek - 1]}  $periodLabel"
    return "$time · ${weekNumbers().weekLabel()}\n$room · $teacher"
}

@Composable
internal fun ImportCourseList(result: ParsedSchedule, collapsible: Boolean, reduceMotion: Boolean) {
    if (!collapsible) {
        CourseList(result.courses)
        return
    }
    var expanded by rememberSaveable(result) { mutableStateOf(false) }
    val motion = MaterialTheme.motionScheme
    val angle = animateFloatAsState(if (expanded) 180f else 0f,
        if (reduceMotion) tween(120) else motion.fastSpatialSpec(), label = "CourseListArrow")
    val requester = remember { BringIntoViewRequester() }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(requester), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "收起全部课程" else "查看全部课程")
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.ExpandMore, null, Modifier.graphicsLayer { rotationZ = angle.value })
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(if (reduceMotion) tween(140) else motion.defaultSpatialSpec(),
                expandFrom = Alignment.Top) + fadeIn(motion.fastEffectsSpec()),
            exit = shrinkVertically(if (reduceMotion) tween(120) else motion.fastSpatialSpec(),
                shrinkTowards = Alignment.Top) + fadeOut(motion.fastEffectsSpec())
        ) {
            // On a tall review sheet the list can otherwise open below the viewport.
            LaunchedEffect(transition.currentState) {
                if (transition.currentState == EnterExitState.Visible) requester.bringIntoView()
            }
            CourseList(result.courses)
        }
    }
}

@Composable
private fun CourseList(courses: List<Course>) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 290.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(courses) { course ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(course.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Hint(course.summary())
                }
            }
        }
    }
}

private fun Course.changeLabel(next: Course): String {
    val days = "一二三四五六日"
    return when {
        dayOfWeek != next.dayOfWeek && dayOfWeek in 1..7 && next.dayOfWeek in 1..7 ->
            "周${days[dayOfWeek - 1]} → 周${days[next.dayOfWeek - 1]}"
        startPeriod != next.startPeriod || endPeriod != next.endPeriod -> "节次变化"
        weeks != next.weeks -> "周次变化"
        room != next.room -> "教室变化"
        teacher != next.teacher -> "教师变化"
        else -> "安排变化"
    }
}

// Keep review choices above the modal's separate saveable-state registry.
@Stable
internal class MergeReview(open: Boolean = false, ids: IntArray = intArrayOf()) {
    var details by mutableStateOf(open)
    var selected by mutableStateOf(ids)
    var protect by mutableStateOf(true)
    var choices by mutableStateOf(intArrayOf())
    var matching by mutableStateOf(false)
    fun pairs() = choices.toPairs()
}

@Composable
internal fun rememberMergeReview(vararg inputs: Any): MergeReview = rememberSaveable(*inputs,
    saver = listSaver(save = { listOf(it.details, it.selected, it.protect, it.choices, it.matching) },
        restore = { values ->
            MergeReview(values[0] as Boolean, values[1] as IntArray).also {
                it.protect = values[2] as Boolean
                it.choices = values[3] as IntArray
                it.matching = values[4] as Boolean
            }
        })) { MergeReview() }

@Composable
internal fun MergePreview(
    profile: ScheduleProfile, calendar: ScheduleCalendar, incoming: ParsedSchedule, monday: LocalDate,
    busy: Boolean, review: MergeReview, moves: List<ScheduleAdjustment>, keepMissing: Boolean,
    onSave: (ScheduleMerge, Set<Int>) -> Unit
) {
    key(profile, calendar.courses, calendar.term.start, incoming, review.choices) {
        val choices = review.pairs()
        val plan by produceState<ScheduleMerge?>(null) {
            value = withContext(Dispatchers.Default) {
                ScheduleMerge.compare(profile, calendar.term.start, calendar.courses, incoming, choices)
            }
        }
        val ready = plan
        if (ready == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else {
            MatchReview(ready, review, busy)
            if (!ready.needsChoice) {
                val accepted = review.selected.toSet()
                val conflicts by key(ready, review.selected, keepMissing, monday, moves) {
                    produceState<List<ScheduleConflict>?>(null) {
                        value = withContext(Dispatchers.Default) {
                            newScheduleConflicts(ready.before, ready.merged(accepted, keepMissing), ready.previousMonday, monday, moves)
                        }
                    }
                }
                val checked = conflicts
                if (checked != null) ConflictWarning(checked)
                MergeSummary(ready, monday, busy || checked == null, review, keepMissing) { onSave(ready, it) }
            }
        }
    }
}

@Composable
internal fun MergeSummary(
    plan: ScheduleMerge, monday: LocalDate, busy: Boolean, review: MergeReview, keepMissing: Boolean = false, save: (Set<Int>) -> Unit
) {
    val accepted = review.selected.toSet()
    val colors = MaterialTheme.colorScheme
    val count = plan.changes.size
    val unresolved = plan.changes.filter { it.legacy && it.previous?.id !in accepted }
    val dateChanged = monday != plan.previousMonday
    Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val headline = when {
                count == 0 -> "课程安排没有变化"
                unresolved.isNotEmpty() -> "核对 $count 项课表差异"
                else -> "发现 $count 项课表变化"
            }
            Text(headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (count > 0) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val counts = buildList {
                        add(Triple("新增", plan.additions, colors.primary))
                        add(Triple("调整", plan.adjustments - unresolved.count { it.adjusted }, colors.tertiary))
                        val preserved = if (keepMissing) plan.changes.count { it.incoming == null && !it.legacy } else 0
                        add(Triple("取消", plan.removals - unresolved.count { !it.adjusted } - preserved, colors.error))
                        if (preserved > 0) add(Triple("保留", preserved, colors.primary))
                        if (unresolved.isNotEmpty()) add(Triple("待核对", unresolved.size, colors.onSurfaceVariant))
                    }
                    for ((label, n, tint) in counts) {
                        Surface(Modifier.weight(1f), color = tint.copy(alpha = .09f), shape = RoundedCornerShape(14.dp)) {
                            Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(n.toString(), color = tint, style = MaterialTheme.typography.titleLarge)
                                Text(label, color = tint, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
            if (count > 0) {
                val examples = remember(plan) {
                    listOfNotNull(plan.changes.firstOrNull { it.previous == null },
                        plan.changes.firstOrNull { it.adjusted }, plan.changes.firstOrNull { it.incoming == null })
                }
                examples.forEach { change ->
                    val (old, next) = change
                    val (label, tint) = when {
                        old == null -> "新增" to colors.primary
                        change.legacy && old.id !in accepted -> "待核对" to colors.onSurfaceVariant
                        next == null && keepMissing && !change.legacy -> "保留" to colors.primary
                        next == null -> "取消" to colors.error
                        else -> "调整" to colors.tertiary
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(label, color = tint, style = MaterialTheme.typography.labelLarge)
                        Text((next ?: requireNotNull(old)).title, Modifier.weight(1f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        if (old != null && next != null) {
                            Text(old.changeLabel(next), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            if (dateChanged) Text("开学日期  ${plan.previousMonday} → $monday，所有课程将按新日期排课。",
                color = colors.error, style = MaterialTheme.typography.bodyMedium)
            if (plan.manualCount > 0) Hint("保留手动添加的 ${plan.manualCount} 条课程。")
            if (plan.editedCount > 0) Hint("保留 ${plan.editedCount} 条课程的个人修改。")
            if (keepMissing && plan.legacyCount > 0) Hint("手动勾选移除的旧记录不受缺失保护。")
            if (plan.hasLegacy) Hint("旧版未记录课程来源。完全一致的课程会标记为已导入。")
            if (plan.legacyCount > 0) {
                Hint("旧记录已勾选 ${accepted.size} / ${plan.legacyCount} 条。未勾选的旧课会保留，可能与新课重复。")
            }
            if (count > 0) TextButton({ review.details = true }, Modifier.align(Alignment.End), enabled = !busy) {
                Text("查看详情")
                Icon(Icons.Rounded.ChevronRight, null)
            }
        }
    }
    val update = plan.needsUpdate(monday)
    if (update) Hint("更新前会自动保存一份课表，可在课表设置中恢复。")
    ActionButton(if (update) "确认更新" else "保留当前课表", Icons.Rounded.Check, !busy && !plan.needsChoice) { save(accepted) }
    if (review.details) AlertDialog(
        onDismissRequest = { review.details = false },
        title = { Text("课表变化 · $count 项") },
        text = {
            LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(plan.changes) { change ->
                    val id = change.previous?.id
                    ChangeDetails(change, id in accepted, keepMissing) { checked ->
                        if (id != null) review.selected = (if (checked) accepted + id else accepted - id).toIntArray()
                    }
                    HorizontalDivider(Modifier.padding(top = 12.dp))
                }
            }
        },
        confirmButton = { TextButton({ review.details = false }) { Text("完成核对") } }
    )
}

@Composable
private fun ChangeDetails(change: CourseChange, selected: Boolean, keepMissing: Boolean, select: (Boolean) -> Unit) {
    val (old, next, applied) = change
    val colors = MaterialTheme.colorScheme
    val (label, tint) = when {
        old == null -> "新增" to colors.primary
        change.legacy && !selected -> "待核对" to colors.onSurfaceVariant
        next == null && keepMissing && !change.legacy -> "保留" to colors.primary
        next == null -> "取消" to colors.error
        else -> "调整" to colors.tertiary
    }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("$label  ${(next ?: requireNotNull(old)).title}", color = tint, style = MaterialTheme.typography.titleMedium)
        if (old != null) {
            if (next != null && old.name != next.name) Text("原课程  ${old.title}")
            Hint("原安排  ${old.summary()}")
            change.alsoPrevious.forEach { Hint("合并前  ${it.summary()}") }
        }
        if (next != null) Text("新安排  ${next.summary()}", style = MaterialTheme.typography.bodyMedium)
        if (change.legacy) {
            val option = if (next == null) "移除这条旧记录" else "用新安排替换这条旧记录"
            Row(Modifier.fillMaxWidth().toggleable(selected, role = Role.Checkbox, onValueChange = select)
                .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(selected, null)
                Spacer(Modifier.width(8.dp))
                Text(option, style = MaterialTheme.typography.labelLarge)
            }
        } else if (keepMissing && next == null) {
            Hint("本次未读取到，原安排将保留。")
        } else if (change.protectedEdit && applied != null) {
            if (next == null) Hint("这门课有个人修改，将转为手动课程保留。")
            else Text("保留个人修改后  ${applied.title}\n${applied.summary()}", color = colors.primary)
        }
    }
}
