package com.example.ntuschedule

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal data class ImportNotice(
    override val message: String,
    val detail: String,
    val snapshotId: Long? = null
) : SnackbarVisuals {
    override val actionLabel = snapshotId?.let { "撤销" }
    override val withDismissAction = true
    override val duration = if (snapshotId == null) SnackbarDuration.Short else SnackbarDuration.Long
}

@Composable
internal fun ImportNoticeHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(state, modifier.widthIn(max = 552.dp).padding(horizontal = 16.dp, vertical = 12.dp)) { data ->
        val notice = data.visuals as ImportNotice
        val colors = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(28.dp), color = colors.surfaceContainerLowest,
            border = BorderStroke(1.dp, colors.outlineVariant), shadowElevation = 4.dp
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)) {
                val stack = maxWidth < 300.dp * LocalDensity.current.fontScale
                @Composable fun Undo() {
                    notice.actionLabel?.let { label ->
                        FilledTonalButton(onClick = data::performAction, shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) { Text(label) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(colors.primaryContainer, MaterialShapes.Cookie7Sided.toShape()),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Check, null, tint = colors.onPrimaryContainer)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(notice.message, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(notice.detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        if (stack) Undo()
                    }
                    if (!stack) Undo()
                    IconButton(onClick = data::dismiss, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Close, "关闭提示", Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
