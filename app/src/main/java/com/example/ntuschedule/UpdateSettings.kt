package com.example.ntuschedule

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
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

private sealed interface UpdatePanel {
    data object Sources : UpdatePanel
    sealed interface Check : UpdatePanel
    data object Checking : Check
    data class Release(val version: ReleaseVersion, val source: UpdateSource, val notes: String) : Check
    data class Failed(val message: String) : Check
}

private fun AnimatedContentTransitionScope<UpdatePanel>.panelTransition(reduced: Boolean): ContentTransform {
    // Fade through so the old and new headings never overlap.
    val outMillis = if (reduced) 60 else 90
    val exit = fadeOut(tween(outMillis, easing = FastOutLinearInEasing))
    val enter = if (reduced) fadeIn(tween(100, outMillis)) else
        fadeIn(tween(180, outMillis, LinearOutSlowInEasing)) +
            slideInVertically(tween(200, 70, LinearOutSlowInEasing)) { it / 20 }
    return (enter togetherWith exit).using(SizeTransform { _, _ -> tween(if (reduced) 160 else 270) })
}

@Composable
internal fun UpdateRows(
    savedSource: UpdateSource,
    onSelect: (UpdateSource) -> Unit,
    openBrowser: (String) -> Unit,
    reduceMotion: Boolean = false,
    check: suspend (UpdateSource) -> ReleaseInfo = UpdateChecker::latest
) {
    var source by remember(savedSource) { mutableStateOf(savedSource) }
    var closing by remember { mutableStateOf(false) }
    // Restore an open picker, never a closing sheet or an abandoned check.
    val panelSaver = remember {
        Saver<UpdatePanel?, Boolean>(
            save = { it == UpdatePanel.Sources && !closing },
            restore = { if (it) UpdatePanel.Sources else null }
        )
    }
    var panel by rememberSaveable(stateSaver = panelSaver) { mutableStateOf<UpdatePanel?>(null) }
    var request by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    // Only the check and retry buttons start a request, never composition or a source change.
    fun checkNow() {
        if (panel != null && panel !is UpdatePanel.Failed) return
        val selected = source
        panel = UpdatePanel.Checking
        request = scope.launch {
            val result = try {
                val info = check(selected)
                UpdatePanel.Release(info.version, selected, info.notes)
            } catch (_: SocketTimeoutException) {
                UpdatePanel.Failed("连接超时，请重试或切换更新来源。")
            } catch (_: IOException) {
                UpdatePanel.Failed("暂时无法获取版本信息，请检查网络或切换更新来源。")
            } catch (_: SecurityException) {
                UpdatePanel.Failed("无法访问网络，请检查应用的联网权限。")
            } catch (_: JSONException) {
                UpdatePanel.Failed("无法读取正式版信息，请切换更新来源。")
            } catch (_: IllegalArgumentException) {
                UpdatePanel.Failed("未找到有效的正式版安装包，请切换更新来源。")
            }
            ensureActive()
            panel = result
        }
    }

    SettingRow(Icons.Rounded.SystemUpdate, "检查更新", "立即检查最新正式版", 1, 4, onClick = ::checkNow)
    SettingRow(Icons.Rounded.Dns, "更新来源", source.label, 2, 4, onClick = {
        if (panel == null) panel = UpdatePanel.Sources
    })

    val current = panel ?: return
    Sheet(onDismiss = {
        request?.cancel()
        panel = null
        closing = false
    }, closing = closing) {
        AnimatedContent(current, modifier = Modifier.fillMaxWidth(),
            transitionSpec = { panelTransition(reduceMotion) }, label = "UpdatePanel") { page ->
            // Outgoing content is still composed during the transition.
            fun active() = !closing && panel == page
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (page) {
                    UpdatePanel.Sources -> UpdateSources(source) { item ->
                        if (active()) {
                            closing = true
                            source = item
                            onSelect(item)
                        }
                    }
                    is UpdatePanel.Check -> UpdateCheck(page, source,
                        cancel = {
                            if (active()) {
                                request?.cancel()
                                closing = true
                            }
                        },
                        retry = { if (active()) checkNow() },
                        switchSource = { if (active()) panel = UpdatePanel.Sources },
                        openBrowser = { if (active()) openBrowser(it) })
                }
            }
        }
    }
}

@Composable
private fun UpdateSources(source: UpdateSource, select: (UpdateSource) -> Unit) {
    SheetTitle("更新来源")
    Hint("检查和下载使用同一来源。选择后会记住，下次自动或手动检查时生效。")
    Spacer(Modifier.height(4.dp))
    UpdateSource.entries.forEachIndexed { index, item ->
        val selected = item == source
        val official = item == UpdateSource.GITHUB
        SettingRow(if (official) Icons.Rounded.Public else Icons.Rounded.Dns,
            if (official) "GitHub 官网" else "镜像 ${index + 1}", item.host,
            index, UpdateSource.entries.size, active = selected, onClick = { select(item) }) {
            RadioButton(selected, onClick = null, modifier = Modifier.semantics { this.selected = selected })
        }
    }
    Hint("第三方镜像可能有同步延迟。连接不畅时可换个镜像，或选择 GitHub 官网。")
}

@Composable
private fun ColumnScope.UpdateCheck(
    page: UpdatePanel.Check,
    source: UpdateSource,
    cancel: () -> Unit,
    retry: () -> Unit,
    switchSource: () -> Unit,
    openBrowser: (String) -> Unit
) {
    val release = page as? UpdatePanel.Release
    val latest = release?.version
    val installed = remember { ReleaseVersion.parse(BuildConfig.VERSION_NAME.removeSuffix("-preview")) }
    val newer = latest != null && latest > installed
    SheetTitle(when {
        page == UpdatePanel.Checking -> "正在检查更新"
        page is UpdatePanel.Failed -> "检查更新失败"
        newer -> "发现新版本 $latest"
        latest == installed -> "未发现新版本"
        else -> "当前版本较新"
    })
    Hint("当前版本 ${BuildConfig.VERSION_NAME} · ${(release?.source ?: source).label}")
    when (page) {
        UpdatePanel.Checking -> {
            LoadingIndicator(Modifier.align(Alignment.CenterHorizontally).padding(12.dp))
            TextButton(onClick = cancel, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("取消") }
            return
        }
        is UpdatePanel.Failed -> {
            Text(page.message, color = MaterialTheme.colorScheme.error)
            ActionButton("重新检查", Icons.Rounded.Refresh, action = retry)
        }
        is UpdatePanel.Release -> {
            if (newer) {
                ReleaseNotesCard(page.version, page.notes, openBrowser)
                Hint("将用默认浏览器打开正式版 APK 下载链接。")
                if (BuildConfig.VERSION_NAME.endsWith("-preview")) {
                    Hint("正式版和预览版可同时安装，课表数据相互独立。")
                }
                ActionButton("前往更新", Icons.AutoMirrored.Rounded.OpenInNew) {
                    openBrowser(page.source.apkUrl(page.version))
                }
            } else {
                Text("此来源的最新正式版为 ${page.version}。")
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = switchSource) { Text("切换来源") }
        TextButton(onClick = { openBrowser(LATEST_RELEASE_URL) }) {
            Text("GitHub 官方发布页")
            Spacer(Modifier.width(4.dp))
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp))
        }
    }
}
