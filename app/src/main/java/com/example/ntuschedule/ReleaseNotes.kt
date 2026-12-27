package com.example.ntuschedule

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
internal fun ReleaseNotesCard(version: ReleaseVersion, notes: String, open: (String) -> Unit) {
    var expanded by remember(version, notes) { mutableStateOf(false) }
    val more = notes.length > 200 || notes.count { it == '\n' } >= 5
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("更新日志", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            if (notes.isNotBlank()) {
                val preview = notes.lineSequence().take(5).joinToString("\n").take(200).trimEnd { it.isHighSurrogate() }
                Text(if (more && !expanded) "$preview…" else notes, style = MaterialTheme.typography.bodyMedium)
                if (more) TextButton({ expanded = !expanded }) {
                    Text(if (expanded) "收起日志" else "展开日志")
                }
            } else Hint("当前更新来源未提供日志。")
            if (notes.isBlank() || notes.endsWith("…")) TextButton({
                open("$PROJECT_URL/releases/tag/v$version")
            }) { Text("在 GitHub 查看更新日志") }
        }
    }
}
