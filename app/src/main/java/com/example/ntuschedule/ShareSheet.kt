package com.example.ntuschedule

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import kotlinx.coroutines.*

class InstallerProvider : FileProvider()

private const val APK_TYPE = "application/vnd.android.package-archive"

// Expose only the copied installer. Never grant a URI for the app's files or databases.
internal suspend fun installerIntent(context: Context): Intent = withContext(Dispatchers.IO) {
    val app = context.applicationInfo
    check(app.splitSourceDirs.isNullOrEmpty())
    val source = File(app.sourceDir)
    val dir = File(context.cacheDir, "shared-apk")
    check(dir.isDirectory || dir.mkdirs())
    val apk = File(dir, "NTU-Schedule-${BuildConfig.VERSION_NAME}.apk")
    // Replace the last complete copy atomically, including after a same-version update.
    val temp = File.createTempFile("install-", ".tmp", dir)
    try {
        source.inputStream().use { input -> temp.outputStream().use { input.copyTo(it) } }
        ensureActive()
        check(temp.length() > 0 && temp.length() == source.length() && temp.renameTo(apk))
    } finally {
        temp.delete()
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.apk", apk)
    Intent(Intent.ACTION_SEND).apply {
        type = APK_TYPE
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, apk.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

@Composable
internal fun ShareSheet(example: ScheduleCalendar?, dismiss: () -> Unit) {
    val context = LocalContext.current
    val data = if (example == null) LocalSchedule.current else remember(example) {
        // Export the visible example independently of the user's empty profile and its preferences.
        ScheduleData(listOf(ScheduleProfile(id = "", name = "示例课表")), example.courses,
            mutablePreferencesOf(Prefs.start to example.term.start.pickerMillis()))
    }
    val state = viewModel<TransferState>()
    val scope = rememberCoroutineScope()
    var prepared by remember { mutableStateOf<Intent?>(null) }
    var preparing by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val export = rememberScheduleExport(state, data) { saved = true }
    val busy = preparing || state.busy || saved || prepared != null

    fun share() {
        if (busy) return
        if (!context.applicationInfo.splitSourceDirs.isNullOrEmpty()) {
            state.message = "当前应用由多个安装包组成，无法分享为单个 APK。"
            return
        }
        preparing = true
        scope.launch {
            try {
                prepared = installerIntent(context.applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.message = "无法准备安装包，请检查可用存储空间。"
            } finally {
                preparing = false
            }
        }
    }

    Sheet(closing = saved || prepared != null, onDismiss = {
        dismiss()
        prepared?.let { send ->
            try {
                context.startActivity(Intent.createChooser(send, "分享 NTU 课程表"))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "没有可用的分享应用", Toast.LENGTH_SHORT).show()
            }
        }
    }) {
        SheetTitle("分享与导出")
        SettingRow(Icons.Rounded.Android, "分享当前安装包",
            "NTU 课程表 ${BuildConfig.VERSION_NAME} · APK", 0, 2, onClick = ::share) {
            if (preparing) LoadingIndicator(Modifier.size(24.dp))
            else Icon(Icons.Rounded.Share, null)
        }
        SettingRow(Icons.Rounded.SaveAlt, "导出课表 JSON",
            "${data.current.name} · ${data.calendar.courses.size} 条课程记录",
            1, 2, onClick = {
                if (!busy) export()
            }) {
            if (state.busy) LoadingIndicator(Modifier.size(24.dp))
            else Icon(Icons.Rounded.ChevronRight, null)
        }
        Hint("安装包不含个人数据。JSON 含课程、教师、地点和样式，不含学校账号、密码、考试安排或宿舍信息。",
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
    }
    TransferError(state)
}
