package com.example.ntuschedule

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp

// Display untrusted release text only. Navigation always uses the validated version and fixed project.
private val link = Regex("""!?\[([^]\n]{0,200})]\([^)\n]{1,1024}\)""")
private val markup = Regex("""<[^>\n]{1,250}>|https?://\S+|[\u0000-\u0008\u000b-\u001f\u007f\u202a-\u202e\u2066-\u2069]""")
private val bullet = Regex("""^[-*+]\s+""")

internal fun releaseNotes(body: String?): String {
    val notes = body.orEmpty().take(16384).lineSequence().mapNotNull { raw ->
        val line = raw.trim()
        if (line.isBlank() || line.startsWith("**[下载") || line.startsWith("支持 Android ") ||
            line.startsWith("![") || line.startsWith("[") && "](" in line && line.endsWith(")")) return@mapNotNull null
        line.replace(link, "$1").replace(markup, "").replace("**", "").replace("`", "")
            .trimStart('#', ' ', '>').replaceFirst(bullet, "• ").trim().takeIf { it.isNotBlank() }
    }.joinToString("\n")
    return if (notes.length > 3000) notes.take(2999).trimEnd { it.isHighSurrogate() } + "…" else notes
}

@Composable
internal fun UpdateAvailable(
    version: ReleaseVersion,
    source: UpdateSource,
    notes: String,
    cancel: () -> Unit,
    download: () -> Unit,
    open: (String) -> Unit,
    switchSource: (() -> Unit)? = null
) {
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        // In landscape and with very large fonts, let the header scroll to leave room for the notes.
        val pinHeader = maxHeight >= 400.dp * LocalDensity.current.fontScale
        Column(Modifier.fillMaxWidth()) {
            if (pinHeader) UpdateHeader(version, source, Modifier.padding(top = 6.dp, bottom = 10.dp))
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().testTag("update-sheet-scroll")
                    .verticalScroll(scroll).padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!pinHeader) UpdateHeader(version, source)
                ReleaseNotesCard(version, notes, open)
                if (BuildConfig.VERSION_NAME.endsWith("-preview")) {
                    Hint("正式版和预览版可同时安装，课表数据相互独立。")
                }
                if (switchSource != null) UpdateLinks(switchSource, open)
            }
            if (scroll.canScrollForward) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            UpdateActions(cancel, download, manual = switchSource != null)
        }
    }
}

@Composable
private fun UpdateHeader(version: ReleaseVersion, source: UpdateSource, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(56.dp).background(colors.primaryContainer, MaterialShapes.Cookie7Sided.toShape()),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(30.dp), tint = colors.primary)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(buildAnnotatedString {
                append("发现新版本 ")
                withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)) {
                    append(version.toString())
                }
            }, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold)
            Text("当前版本 ${BuildConfig.VERSION_NAME} · ${source.label}",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun UpdateActions(cancel: () -> Unit, download: () -> Unit, manual: Boolean) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = cancel, modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            shapes = ButtonDefaults.shapes(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)) {
            Text("取消", style = MaterialTheme.typography.titleMedium)
        }
        Button(onClick = download, modifier = Modifier.weight(1.8f).heightIn(min = 56.dp),
            shapes = ButtonDefaults.shapes(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (manual) "前往更新" else "浏览器下载", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun ReleaseNotesCard(version: ReleaseVersion, notes: String, open: (String) -> Unit) {
    var expanded by rememberSaveable(version.toString(), notes) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val more = notes.length > 200 || notes.count { it == '\n' } >= 5
    val lines = remember(notes, expanded) {
        val preview = if (!more || expanded) notes else {
            val firstLines = notes.lineSequence().take(5).joinToString("\n")
            if (firstLines.length <= 200) firstLines else
                firstLines.take(200).trimEnd { it.isWhitespace() || it.isHighSurrogate() } + "…"
        }
        preview.lines().filter { it.isNotBlank() }
    }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLowest) {
        Column(Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
            .padding(horizontal = 18.dp).padding(top = 4.dp, bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("更新日志", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (more) TextButton({ expanded = !expanded }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(if (expanded) "收起日志" else "展开日志")
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (lines.isEmpty()) Hint("当前更新来源未提供日志。")
                lines.forEachIndexed { i, line ->
                    val item = line.startsWith("• ")
                    val section = !item && line.length <= 28 && lines.getOrNull(i + 1)?.startsWith("• ") == true
                    Text(buildAnnotatedString {
                        if (item) withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)) {
                            append("• ")
                        }
                        append(if (item) line.drop(2) else line)
                    }, color = if (section) colors.primary else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            textIndent = if (item) TextIndent(restLine = 12.sp) else TextIndent.None,
                            fontWeight = if (section) FontWeight.SemiBold else FontWeight.Normal))
                }
            }
            if (notes.isBlank() || notes.endsWith("…")) TextButton({
                open("$PROJECT_URL/releases/tag/v$version")
            }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Text("在 GitHub 查看更新日志")
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp))
            }
        }
    }
}
