package com.example.ntuschedule

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import com.example.ntuschedule.ui.theme.accents
import com.example.ntuschedule.ui.theme.ink
import com.example.ntuschedule.ui.theme.palettes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(back: () -> Unit, appearance: () -> Unit, profile: (String) -> Unit, about: () -> Unit,
    layout: () -> Unit, options: () -> Unit, bells: (String) -> Unit, subjects: () -> Unit, backup: () -> Unit) {
    val repo = LocalRepo.current
    val data = LocalSchedule.current
    var datePicker by remember { mutableStateOf(false) }
    Page("设置", back) {
        SettingRow(Icons.Rounded.GridView, "课程格子与周表", "对齐、大小、文字和时间轴", 0, 4, onClick = layout)
        SettingRow(Icons.AutoMirrored.Rounded.Label, "课程简称与配色", "为同名课程设置简称和颜色", 1, 4, onClick = subjects)
        SettingRow(Icons.Rounded.Palette, "外观与配色", "深浅模式、主题色和壁纸", 2, 4, onClick = appearance)
        SettingRow(Icons.Rounded.Tune, "日程与操作", "首页、课程信息、动效和触感", 3, 4, onClick = options)
        SectionTitle("学期")
        SettingRow(Icons.Rounded.CalendarMonth, "默认开学日期", "${data.defaultStart} · 第一周周一", 0, 3,
            onClick = { datePicker = true })
        SettingRow(Icons.Rounded.Schedule, "作息时间", data.bells.description, 1, 3,
            onClick = { bells(data.current.id) })
        SettingRow(Icons.AutoMirrored.Rounded.EventNote, data.current.name, "独立样式、开学日期和调休", 2, 3,
            onClick = { profile(data.current.id) })
        SectionTitle("备份与恢复")
        SettingRow(Icons.Rounded.FolderCopy, "课表备份与恢复", "保存课程和样式，或从备份新建课表", onClick = backup)
        SectionTitle("学校账号 · 教务与宿舍电量共用")
        AccountSettings(showSession = true)
        SectionTitle("应用")
        SettingRow(Icons.Rounded.Info, "关于 NTU 课程表", "版本 ${BuildConfig.VERSION_NAME}", onClick = about)
    }
    if (datePicker) CalendarDialog("第一周的周一", data.defaultStart, mondayOnly = true, close = { datePicker = false }) {
        repo.edit { prefs ->
            prefs[Prefs.start] = it.pickerMillis()
            prefs[Prefs.explicitDefault] = true
        }
        datePicker = false
    }
}

@Composable
fun AppearanceScreen(back: () -> Unit) {
    val data = LocalSchedule.current
    val repo = LocalRepo.current
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var options by remember { mutableStateOf(data.options) }
    fun setOptions(next: ViewOptions) {
        options = next
        repo.edit { prefs ->
            val saved = ViewOptions.read(prefs[Prefs.options])
            prefs[Prefs.options] = saved.copy(night = next.night, wallpaperOpacity = next.wallpaperOpacity).encode()
        }
    }
    fun wallpaper(value: String) {
        repo.edit { it[Prefs.wallpaper] = value }
        if (data.wallpaper.isNotEmpty() && value != data.wallpaper) {
            runCatching { context.contentResolver.releasePersistableUriPermission(data.wallpaper.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                wallpaper(uri.toString())
            } catch (_: SecurityException) {
                Toast.makeText(context, "无法读取图片，请换一张重试", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Page("外观与配色", back) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(colors.surfaceContainer)) {
            if (data.wallpaper.isNotEmpty()) AsyncImage(model = data.wallpaper, contentDescription = null, alpha = options.wallpaperOpacity / 100f,
                contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(Modifier.fillMaxWidth().background(colors.primary, RoundedCornerShape(21.dp))
                    .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("下一节课", Modifier.weight(1f), color = colors.onPrimary, style = MaterialTheme.typography.titleLarge)
                    OrbitArt(Modifier.size(74.dp))
                }
                listOf("高等数学", "大学英语").forEachIndexed { i, name ->
                    val swatch = ink(i, data.palette)
                    val bg by animateColorAsState(swatch.paper, MaterialTheme.motionScheme.defaultEffectsSpec())
                    Row(Modifier.fillMaxWidth().background(bg, RoundedCornerShape(17.dp)).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), color = swatch.text, fontWeight = FontWeight.SemiBold)
                        SubjectMark(i, swatch, Modifier.size(24.dp))
                    }
                }
            }
        }
        SectionTitle("深浅模式")
        ChoiceRow(listOf("跟随系统", "浅色", "深色"), options.night) { setOptions(options.copy(night = it)) }
        SectionTitle("主题色")
        Column(Modifier.background(colors.surfaceContainerLowest, RoundedCornerShape(24.dp)).padding(10.dp)) {
            accents.indices.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    for (i in row) {
                        val active = i == data.accent
                        val radius by animateDpAsState(if (active) 14.dp else 28.dp, MaterialTheme.motionScheme.defaultSpatialSpec())
                        val swatch = accents[i]
                        Box(Modifier.size(58.dp).padding(5.dp).clip(RoundedCornerShape(radius.coerceAtLeast(0.dp)))
                            .background(swatch.day).clickable { repo.edit { it[Prefs.accent] = i } }
                            .semantics { selected = active; contentDescription = swatch.name }, contentAlignment = Alignment.Center) {
                            if (active) Icon(Icons.Rounded.Check, null, tint = Color.White)
                        }
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("跟随系统取色", Modifier.weight(1f))
                    Switch(data.accent == accents.size, { on -> repo.edit { it[Prefs.accent] = if (on) accents.size else 0 } })
                }
            }
        }
        SectionTitle("课程配色")
        palettes.forEachIndexed { index, label ->
            SettingRow(Icons.Rounded.ColorLens, label, index = index, count = palettes.size, active = index == data.palette,
                onClick = { repo.edit { it[Prefs.palette] = index } }) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(5) { i -> Box(Modifier.size(19.dp).background(ink(i, index).paper, CircleShape)) }
                    if (index == data.palette) Icon(Icons.Rounded.Check, null, tint = colors.primary)
                }
            }
        }
        SectionTitle("壁纸")
        SettingRow(Icons.Rounded.Image, "选择图片", onClick = { pick.launch(arrayOf("image/*")) })
        if (data.wallpaper.isNotEmpty()) {
            NumberOption("壁纸不透明度", options.wallpaperOpacity, 0..75, "%",
                preview = { options = options.copy(wallpaperOpacity = it) }) {
                setOptions(options.copy(wallpaperOpacity = it))
            }
            TextButton(onClick = { wallpaper("") }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("移除壁纸") }
        }
    }
}

private val licenseHeading = Regex("""^(GNU GENERAL PUBLIC LICENSE|Preamble|\d+\. |(END OF )?TERMS AND CONDITIONS|How to Apply )""")

@Composable
fun AboutScreen(back: () -> Unit) {
    val context = LocalContext.current
    val repo = LocalRepo.current
    var count by remember { mutableIntStateOf(0) }
    var showLicense by rememberSaveable { mutableStateOf(false) }
    Page("关于", back) {
        CalendarArt(Modifier.size(150.dp).align(Alignment.CenterHorizontally))
        Text("NTU 课程表", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(20.dp))
        SettingRow(Icons.Rounded.Info, "版本", BuildConfig.VERSION_NAME, 0, 4, onClick = {
            if (++count == 3) {
                count = 0
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("author_qq", "2451177632"))
                Toast.makeText(context, "已复制作者 QQ", Toast.LENGTH_SHORT).show()
            }
        }) {}
        UpdateRows(LocalSchedule.current.updateSource,
            onSelect = { source -> repo.edit {
                if (it[Prefs.updateSource] != source.host) it.clearUpdateNotice()
                it[Prefs.updateSource] = source.host
            } },
            openBrowser = { context.openInBrowser(it) },
            reduceMotion = LocalSchedule.current.options.reduceMotion)
        SettingRow(Icons.Rounded.Gavel, "开源许可证", "GPL-3.0-only", 3, 4, onClick = { showLicense = true })
        Spacer(Modifier.height(12.dp))
        ToggleOption("每天自动检查更新", LocalSchedule.current.autoUpdate,
            "联网时通过所选来源检查正式版。发现新版后在首页提醒，下载前会征求确认。") { enabled ->
            repo.edit { prefs ->
                prefs[Prefs.autoUpdate] = enabled
                if (!enabled) prefs.clearUpdateNotice()
            }
        }
        Hint("© 2026 UWPBOOM", Modifier.align(Alignment.CenterHorizontally).padding(top = 24.dp))
    }
    if (showLicense) Sheet({ showLicense = false }) {
        val paragraphs by produceState(emptyList<String>(), context) {
            value = withContext(Dispatchers.IO) {
                // Reflow the plain-text license for narrow screens, keeping paragraph breaks.
                val whitespace = Regex("""\s+""")
                context.assets.open("LICENSE").bufferedReader().use { it.readText() }
                    .replace("\r\n", "\n").trim().split("\n\n").mapIndexed { index, paragraph ->
                        if (index == 0) paragraph.lines().joinToString("\n") { it.trim() }
                        else paragraph.trim().replace(whitespace, " ")
                    }
            }
        }
        SheetTitle("GNU GPL 第 3 版")
        Hint("NTU 课程表 © 2026 UWPBOOM\n仅适用第 3 版（GPL-3.0-only）。在法律允许的范围内，本软件不提供任何担保。")
        TextButton(onClick = { context.openInBrowser(PROJECT_URL) }) {
            Text("在 GitHub 查看源码")
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)
            .clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(paragraphs) { paragraph ->
                val typography = MaterialTheme.typography
                Text(paragraph, style = if (licenseHeading.containsMatchIn(paragraph)) typography.titleMedium else typography.bodyMedium)
            }
        }
    }
}
