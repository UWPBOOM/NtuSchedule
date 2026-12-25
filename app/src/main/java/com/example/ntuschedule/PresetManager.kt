package com.example.ntuschedule

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal enum class PresetPanel { NEW, LIST }
private enum class ChangePreset { CREATE, RENAME, REPLACE, DELETE }

/** Edit the same draft as the layout page. Cancel discards both geometry and preset changes. */
@Composable
internal fun PresetManager(
    panel: PresetPanel, library: LayoutPresets, style: GridLayout, close: () -> Unit,
    set: (LayoutPresets) -> Unit, apply: (GridLayout) -> Unit
) {
    var action by rememberSaveable { mutableStateOf(if (panel == PresetPanel.NEW) ChangePreset.CREATE else null) }
    var target by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf<String?>(null) }
    val active = library.items.firstOrNull { it.name == target }
    fun end() {
        if (panel == PresetPanel.NEW) close()
        action = null
    }

    if (panel == PresetPanel.LIST) Sheet(close) {
        SheetTitle("我的预设")
        Hint("点名称应用预设。预设可以跨课表使用，点编辑器的「完成」后保存。", Modifier.padding(horizontal = 6.dp, vertical = 8.dp))
        library.items.forEachIndexed { index, preset ->
            val layout = preset.style
            val height = if (layout.autoHeight) "自动高度" else "单节 ${layout.height} dp"
            val summary = "$height · 宽 ${layout.width}% · " + listOf("填色", "侧边条", "描边")[layout.cardStyle]
            SettingRow(if (style == layout) Icons.Rounded.CheckCircle else Icons.Rounded.Bookmark, preset.name, summary,
                index, library.items.size, active = style == layout, onClick = { apply(layout) }) {
                Box {
                    IconButton(onClick = { menu = preset.name }) { Icon(Icons.Rounded.MoreVert, "管理${preset.name}") }
                    DropdownMenu(expanded = menu == preset.name, onDismissRequest = { menu = null }) {
                        fun change(operation: ChangePreset) {
                            target = preset.name
                            text = preset.name
                            action = operation
                            menu = null
                        }
                        DropdownMenuItem(text = { Text("重命名") }, onClick = { change(ChangePreset.RENAME) })
                        DropdownMenuItem(text = { Text("用当前样式替换") }, onClick = { change(ChangePreset.REPLACE) })
                        DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                            onClick = { change(ChangePreset.DELETE) })
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        ActionButton("将当前样式另存为预设", Icons.Rounded.BookmarkAdd) {
            text = ""
            target = ""
            action = ChangePreset.CREATE
        }
        TextButton(onClick = close, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("返回编辑器") }
    }

    when (action) {
        ChangePreset.CREATE, ChangePreset.RENAME -> {
            val rename = action == ChangePreset.RENAME
            val name = text.trim()
            val duplicate = name in listOf("默认", "紧凑", "舒展", "描边") ||
                library.items.any { it.name == name && (!rename || it.name != target) }
            AlertDialog(onDismissRequest = ::end, title = { Text(if (rename) "重命名预设" else "另存为预设") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        EditorField(text, "预设名称", Modifier.fillMaxWidth()) { text = it.take(18) }
                        if (duplicate) Text("已有同名预设，请换个名称。", color = MaterialTheme.colorScheme.error)
                        else Hint("保留格子、文字和周表设置。课程内容不会复制。")
                    }
                },
                confirmButton = {
                    TextButton(enabled = name.isNotBlank() && !duplicate && (!rename || name != target), onClick = {
                        val updated = if (rename && active != null) library.drop(target).keep(name, active.style)
                            else library.keep(name, style)
                        set(updated)
                        end()
                    }) { Text("确定") }
                },
                dismissButton = { TextButton(onClick = ::end) { Text("取消") } })
        }
        ChangePreset.DELETE -> ConfirmDelete("删除「$target」？", "已套用的课表会保留原来的样式。", ::end) {
            set(library.drop(target))
            end()
        }
        ChangePreset.REPLACE -> AlertDialog(onDismissRequest = ::end, title = { Text("替换「$target」？") },
            text = { Text("当前的格子、文字和周表设置将替换原来的预设。") },
            confirmButton = { TextButton(onClick = { set(library.keep(target, style)); end() }) { Text("替换") } },
            dismissButton = { TextButton(onClick = ::end) { Text("取消") } })
        null -> Unit
    }
}
