package com.example.ntuschedule

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.json.JSONException

internal fun browserIntent(url: String) = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
    addCategory(Intent.CATEGORY_BROWSABLE)
    // Resolve a generic web link so a GitHub app link cannot take over the update.
    selector = Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
}

internal fun Context.openInBrowser(url: String) {
    try {
        startActivity(browserIntent(url))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(this, "无法打开浏览器，请检查默认浏览器设置", Toast.LENGTH_SHORT).show()
    }
}

private sealed interface UpdateStatus {
    data object Checking : UpdateStatus
    data class Release(val version: ReleaseVersion, val source: UpdateSource) : UpdateStatus
    data class Failed(val message: String) : UpdateStatus
}

@Composable
internal fun UpdateRows(
    savedSource: UpdateSource,
    onSelect: (UpdateSource) -> Unit,
    openBrowser: (String) -> Unit,
    check: suspend (UpdateSource) -> ReleaseVersion = UpdateChecker::latest
) {
    var source by remember(savedSource) { mutableStateOf(savedSource) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var status by remember { mutableStateOf<UpdateStatus?>(null) }
    var request by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    fun dismiss() {
        request?.cancel()
        status = null
    }

    // Only the check and retry buttons start a request, never composition or a source change.
    fun checkNow() {
        if (status != null && status !is UpdateStatus.Failed) return
        val selected = source
        status = UpdateStatus.Checking
        request = scope.launch {
            val result = try {
                UpdateStatus.Release(check(selected), selected)
            } catch (_: SocketTimeoutException) {
                UpdateStatus.Failed("连接超时，请重试或切换更新来源。")
            } catch (_: IOException) {
                UpdateStatus.Failed("暂时无法获取版本信息，请检查网络或切换更新来源。")
            } catch (_: SecurityException) {
                UpdateStatus.Failed("无法访问网络，请检查应用的联网权限。")
            } catch (_: JSONException) {
                UpdateStatus.Failed("无法读取正式版信息，请切换更新来源。")
            } catch (_: IllegalArgumentException) {
                UpdateStatus.Failed("未找到有效的正式版安装包，请切换更新来源。")
            }
            ensureActive()
            status = result
        }
    }

    SettingRow(Icons.Rounded.SystemUpdate, "检查更新", "仅在点击时检查正式版", 1, 4, onClick = ::checkNow)
    SettingRow(Icons.Rounded.Dns, "更新来源", source.label, 2, 4, onClick = { choosing = true })

    if (choosing) Sheet({ choosing = false }) {
        SheetTitle("更新来源")
        Hint("检查和下载使用同一来源。选择后会记住，下次点击“检查更新”时生效。")
        Spacer(Modifier.height(4.dp))
        UpdateSource.entries.forEachIndexed { index, item ->
            val selected = item == source
            val official = item == UpdateSource.GITHUB
            SettingRow(if (official) Icons.Rounded.Public else Icons.Rounded.Dns,
                if (official) "GitHub 官网" else "镜像 ${index + 1}", item.host,
                index, UpdateSource.entries.size, active = selected, onClick = {
                    source = item
                    onSelect(item)
                    choosing = false
                }) {
                RadioButton(selected, onClick = null, modifier = Modifier.semantics { this.selected = selected })
            }
        }
        Hint("第三方镜像可能有同步延迟。连接不畅时可换个镜像，或选择 GitHub 官网。")
    }

    status?.let { current ->
        Sheet(::dismiss) {
            val release = current as? UpdateStatus.Release
            val latest = release?.version
            val installed = ReleaseVersion.parse(BuildConfig.VERSION_NAME.removeSuffix("-preview"))
            val newer = latest != null && latest > installed
            SheetTitle(when {
                current == UpdateStatus.Checking -> "正在检查更新"
                current is UpdateStatus.Failed -> "检查更新失败"
                newer -> "发现新版本 $latest"
                latest == installed -> "未发现新版本"
                else -> "当前版本较新"
            })
            Hint("当前版本 ${BuildConfig.VERSION_NAME} · ${(release?.source ?: source).label}")
            when (current) {
                UpdateStatus.Checking -> {
                    LoadingIndicator(Modifier.align(Alignment.CenterHorizontally).padding(12.dp))
                    TextButton(onClick = ::dismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("取消") }
                }
                is UpdateStatus.Failed -> {
                    Text(current.message, color = MaterialTheme.colorScheme.error)
                    ActionButton("重新检查", Icons.Rounded.Refresh, action = ::checkNow)
                }
                is UpdateStatus.Release -> {
                    if (newer) {
                        Text("将用默认浏览器打开正式版 APK 下载链接。")
                        if (BuildConfig.VERSION_NAME.endsWith("-preview")) {
                            Hint("正式版和预览版可同时安装，课表数据相互独立。")
                        }
                        ActionButton("前往更新", Icons.AutoMirrored.Rounded.OpenInNew) {
                            openBrowser(current.source.apkUrl(current.version))
                        }
                    } else {
                        Text("此来源的最新正式版为 ${current.version}。")
                    }
                }
            }
            if (current != UpdateStatus.Checking) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { dismiss(); choosing = true }) { Text("切换来源") }
                    TextButton(onClick = { openBrowser(LATEST_RELEASE_URL) }) {
                        Text("GitHub 官方发布页")
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
