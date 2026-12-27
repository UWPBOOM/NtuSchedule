package com.example.ntuschedule

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun ToggleOption(
    label: String, checked: Boolean, summary: String = "", index: Int = 0, count: Int = 1, set: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val feedback = LocalSchedule.current.options.haptic
    Row(Modifier.fillMaxWidth().clip(groupShape(index, count)).background(MaterialTheme.colorScheme.surfaceContainerLowest)
        .toggleable(checked, role = Role.Switch) {
            if (feedback) haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            set(it)
        }.padding(horizontal = 17.dp, vertical = 11.dp).heightIn(min = 38.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            if (summary.isNotBlank()) Hint(summary)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
fun NumberOption(
    label: String, value: Int, range: IntRange, unit: String = "dp", index: Int = 0, count: Int = 1,
    preview: ((Int) -> Unit)? = null, change: (Int) -> Unit
) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest, groupShape(index, count))
        .padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { change(value - 1) }, enabled = value > range.first, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Remove, "减小$label", Modifier.size(19.dp))
            }
            Text("$value $unit", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                fontSize = 14.sp, modifier = Modifier.widthIn(min = 42.dp))
            IconButton(onClick = { change(value + 1) }, enabled = value < range.last, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Add, "增大$label", Modifier.size(19.dp))
            }
        }
        val slider = remember(range) { SliderState(value.toFloat(), trackRange = range.first.toFloat()..range.last.toFloat()) }
        slider.value = value.toFloat()
        var pending by remember(label, range) { mutableStateOf<Int?>(null) }
        Slider(slider, {
            val next = it.roundToInt().coerceIn(range)
            if (preview == null) change(next) else {
                pending = next
                preview(next)
            }
        }, Modifier.fillMaxWidth().semantics { contentDescription = label },
            onValueChangeFinished = {
                pending?.let(change)
                pending = null
            })
    }
}

@Composable
fun ChoiceRow(labels: List<String>, selected: Int, change: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    Row(Modifier.selectableGroup().fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, label ->
            val checked = selected == i
            val bg by animateColorAsState(if (checked) colors.primary else colors.surfaceContainerHigh, motion.fastEffectsSpec())
            val fg by animateColorAsState(if (checked) colors.onPrimary else colors.onSurface, motion.fastEffectsSpec())
            val r by animateDpAsState(if (checked) 22.dp else 7.dp, motion.fastSpatialSpec())
            val radius = r.coerceAtLeast(0.dp)
            val left = if (i == 0) 24.dp else radius
            val right = if (i == labels.lastIndex) 24.dp else radius
            Box(Modifier.weight(1f).clip(RoundedCornerShape(left, right, right, left)).background(bg)
                .selectable(checked, role = Role.RadioButton, onClick = { change(i) })
                .heightIn(min = 46.dp).padding(horizontal = 2.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center) {
                Text(label, color = fg, style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

@Composable
fun OptionsScreen(back: () -> Unit, agendaOptions: () -> Unit) {
    val data = LocalSchedule.current
    val repo = LocalRepo.current
    var v by remember { mutableStateOf(data.options) }
    fun set(next: ViewOptions) {
        v = next
        repo.edit { it[Prefs.options] = next.encode() }
    }
    Page("日程与操作", back) {
        SectionTitle("启动时显示")
        ChoiceRow(listOf("上次视图", "日程", "周表"), v.startView) { set(v.copy(startView = it)) }
        SectionTitle("日程")
        SettingRow(Icons.Rounded.ViewAgenda, "日程卡片样式", "高度、对齐、信息顺序和时间轴", onClick = agendaOptions)
        ToggleOption("下一节课", v.showFocus, "显示课程倒计时和上课进度", 0, 7) { set(v.copy(showFocus = it)) }
        ToggleOption("日期下方的课程圆点", v.showDots, index = 1, count = 7) { set(v.copy(showDots = it)) }
        ToggleOption("课程图案", v.showMarks, index = 2, count = 7) { set(v.copy(showMarks = it)) }
        ToggleOption("上课地点", v.showRoom, index = 3, count = 7) { set(v.copy(showRoom = it)) }
        ToggleOption("任课教师", v.showTeacher, index = 4, count = 7) { set(v.copy(showTeacher = it)) }
        ToggleOption("课程节次", v.showPeriod, index = 5, count = 7) { set(v.copy(showPeriod = it)) }
        ToggleOption("隐藏今天已结束的课", v.hideFinished, "周表仍显示全部课程", 6, 7) { set(v.copy(hideFinished = it)) }
        SectionTitle("操作反馈")
        ToggleOption("轻触振动", v.haptic, "切换视图和打开课程详情时反馈", 0, 3) { set(v.copy(haptic = it)) }
        ToggleOption("减少动态效果", v.reduceMotion, "减弱弹性，关闭卡片错位入场和滑动视差", 1, 3) { set(v.copy(reduceMotion = it)) }
        ToggleOption("查看课表时保持亮屏", v.keepAwake, "离开课表后恢复系统设置", 2, 3) { set(v.copy(keepAwake = it)) }
        TextButton(onClick = {
            set(ViewOptions(night = v.night, wallpaperOpacity = v.wallpaperOpacity))
        }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("恢复本页默认设置") }
    }
}

private val alignmentLabels = listOf("左上", "顶部居中", "右上", "靠左", "居中", "靠右", "左下", "底部居中", "右下")

@Composable
internal fun AlignmentPicker(align: Int, set: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val haptic = LocalHapticFeedback.current
    val feedback = LocalSchedule.current.options.haptic
    Row(Modifier.fillMaxWidth().background(colors.surfaceContainerLowest, RoundedCornerShape(24.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("内容对齐", style = MaterialTheme.typography.titleMedium)
            AnimatedContent(align) {
                Text(alignmentLabels[it], style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    color = colors.primary)
            }
        }
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) { r ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(3) { c ->
                        val pos = 3 * r + c
                        val on = align == pos
                        val radius by animateDpAsState(if (on) 18.dp else 8.dp, motion.fastSpatialSpec())
                        val bg by animateColorAsState(if (on) colors.primary else colors.surfaceContainer, motion.fastEffectsSpec())
                        val fg by animateColorAsState(if (on) colors.onPrimary else colors.onSurfaceVariant, motion.fastEffectsSpec())
                        Box(Modifier.size(width = 52.dp, height = 42.dp).clip(RoundedCornerShape(radius.coerceAtLeast(0.dp)))
                            .background(bg).selectable(on, role = Role.RadioButton) {
                                if (feedback && !on) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                set(pos)
                            }.semantics { contentDescription = alignmentLabels[pos] }.padding(8.dp),
                            contentAlignment = androidx.compose.ui.BiasAlignment(c - 1f, r - 1f)) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = when (c) {
                                0 -> Alignment.Start; 1 -> Alignment.CenterHorizontally; else -> Alignment.End
                            }) {
                                Box(Modifier.size(20.dp, 3.dp).background(fg, CircleShape))
                                Box(Modifier.size(13.dp, 3.dp).background(fg, CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
}
