package com.example.ntuschedule

import androidx.activity.compose.LocalActivity
import android.content.Context
import android.net.Uri
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ntuschedule.portal.*
import java.time.LocalDate
import kotlinx.coroutines.*

// Only parsed timetable fields survive rotation. Never put credentials or raw web documents in a Bundle.
internal class ImportDraft : ViewModel() {
    val preview = mutableStateOf<ParsedSchedule?>(null)
    val source = mutableStateOf("")
}

@Composable
fun LoginScreen(back: () -> Unit) = LoginScreen(back, null)

@Composable
internal fun LoginScreen(back: () -> Unit, onUpdated: ((String, Long, String) -> Unit)?) {
    val data = LocalSchedule.current
    val repo = LocalRepo.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val inferred = remember { AcademicTerm.at(LocalDate.now(campusZone)) }
    var year by rememberSaveable { mutableIntStateOf(inferred.year) }
    var semester by rememberSaveable { mutableIntStateOf(inferred.semester) }
    val profileStart = data.importStart(data.current.id)
    var start by rememberSaveable { mutableStateOf(inferred.importStart(profileStart)?.pickerMillis()) }
    var dateChosen by rememberSaveable { mutableStateOf(false) }
    val term = AcademicTerm(year, semester)
    fun selectTerm(next: AcademicTerm) {
        if (term == next) return
        year = next.year
        semester = next.semester
        start = next.importStart(profileStart)?.pickerMillis()
        dateChosen = false
    }
    var browsing by rememberSaveable { mutableStateOf(false) }
    var datePicker by remember { mutableStateOf(false) }
    var yearPicker by remember { mutableStateOf(false) }
    val draft = viewModel<ImportDraft>()
    var preview by draft.preview
    var retry by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var source by draft.source

    fun parse(label: String, local: Boolean = false, input: () -> String) {
        if (busy || preview != null) return
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { CourseParser.parse(input()) }
                if (result.courses.isEmpty()) error = "未识别出有效课程，请核对学期和课表内容。原课表已保留。"
                else {
                    source = label
                    val reported = result.firstMonday
                    if (!dateChosen && reported != null) {
                        val requested = if (local) AcademicTerm.at(reported) else term
                        selectTerm(requested)
                        start = requested.importStart(profileStart, reported)?.pickerMillis()
                    }
                    preview = result
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "无法读取课表，请使用完整的教务系统课表网页或 JSON 文件（不超过 4 MB）。"
            } finally { busy = false }
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) parse("本地文件", local = true) { readLocalFile(context, uri) }
    }
    fun save(result: ParsedSchedule, checked: ImportReview, merge: ScheduleMerge? = null,
             accepted: Set<Int> = emptySet(), keepMissing: Boolean = false) {
        val monday = start ?: return
        if (busy || !result.canReplace || monday.pickerDate() !in term) return
        busy = true
        val id = data.current.id
        scope.launch {
            try {
                val (count, snapshotId) = if (merge == null) repo.dao.importSchedule(id, result, monday, data.current,
                    data.calendar.courses, checked.ignored, data.calendar.term.start.pickerMillis())
                    else repo.dao.mergeSchedule(merge, accepted, monday, keepMissing, checked.ignored)
                val message = if (merge == null) "已导入 $count 条课程记录" else "更新完成，共 $count 条课程记录"
                preview = null
                back()
                if (snapshotId != null && onUpdated != null) onUpdated(id, snapshotId, message)
                else Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            } catch (_: StaleSchedule) {
                error = "课表已发生变化，请重新核对后再更新。"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "未能保存，请检查可用空间后重试。"
            } finally { busy = false }
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (browsing) {
            PortalScreen(term, querySignal = retry, onClose = { browsing = false }, onPayload = { payload, fromPage ->
                val label = if (fromPage) "网页当前课表 · 请核对网页所选学期" else "${term.yearLabel} 学年 · ${term.semesterLabel}"
                parse(label) { payload }
            })
        } else {
            Page("导入课表", back) {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(28.dp))
                    .padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("南通大学", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("在学校页面完成登录和多因子认证后，自动查询所选学期的课程。",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    CalendarArt(Modifier.size(90.dp))
                }
                SectionTitle("导入到「${data.current.name}」")
                SettingRow(Icons.Rounded.School, "${term.yearLabel} 学年", index = 0, count = 2,
                    onClick = { yearPicker = true })
                SettingRow(Icons.Rounded.DateRange, "第一周的周一", start?.pickerDate()?.toString() ?: "请选择开学日期", 1, 2,
                    onClick = { datePicker = true })
                Spacer(Modifier.height(4.dp))
                Segment("第一学期", "第二学期", semester == 12, Modifier.fillMaxWidth()) {
                    selectTerm(AcademicTerm(year, if (it) 12 else 3))
                }
                if (start == null) Hint("尚未设置本学期的开学日期。可先查询，再在核对课程时选择第一周的周一。")
                SectionTitle("登录选项")
                AccountSettings()
                Spacer(Modifier.height(18.dp))
                ActionButton("前往统一身份认证", Icons.Rounded.Lock, !busy) { browsing = true }
                TextButton(onClick = { file.launch(arrayOf("text/html", "application/json", "text/plain", "application/xhtml+xml")) },
                    modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("从 HTML 或 JSON 文件导入")
                }
            }
        }
        if (busy) LoadingIndicator(Modifier.align(Alignment.Center))
    }
    if (yearPicker) Sheet({ yearPicker = false }) {
        SheetTitle("选择学年")
        val years = (inferred.year + 3 downTo inferred.year - 5).toList()
        years.forEachIndexed { i, y ->
            SettingRow(Icons.Rounded.DateRange, "$y–${y + 1}", index = i, count = years.size, active = y == year,
                onClick = { selectTerm(AcademicTerm(y, semester)); yearPicker = false }) {
                if (y == year) Icon(Icons.Rounded.Check, null)
            }
        }
    }
    preview?.let { result ->
        val id = data.current.id
        val calendar = data.calendar
        val previous = calendar.term.start
        val moves = data.moves(id)
        val monday = start?.pickerDate()
        val sameTerm = previous in term && (result.firstMonday == null || result.firstMonday in term)
        val ignored by key(id, term) {
            remember { repo.dao.ignored(id, term.year, term.semester) }.collectAsStateWithLifecycle(initialValue = null)
        }
        val checked by key(result, data.current, calendar.courses, previous, monday, moves, sameTerm, ignored) {
            val hidden = ignored
            produceState<ImportReview?>(null) {
                if (hidden != null && monday != null) value = withContext(Dispatchers.Default) {
                    reviewImport(calendar.courses, result, hidden, previous, monday, moves, sameTerm)
                }
            }
        }
        val review = rememberMergeReview(result, data.current, calendar.courses, previous, monday ?: LocalDate.MIN, ignored.orEmpty())
        var confirmOverwrite by remember(result, checked) { mutableStateOf(false) }
        Sheet({ if (!busy) preview = null }) {
            SheetTitle("核对课程")
            Text("${result.subjects} 门课程 · ${result.courses.size} 条记录", style = MaterialTheme.typography.titleLarge)
            val dateLabel = start?.pickerDate()?.let { "$it 开学" } ?: "请先选择开学日期"
            Hint("$source\n导入到「${data.current.name}」 · $dateLabel")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val reported = result.firstMonday
                val origin = if (source == "本地文件") "文件" else "教务系统"
                if (reported != null && reported !in term) {
                    Text("${origin}日期 $reported 与所选学期不符，请核对。", Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.error)
                } else if (reported != null && reported != start?.pickerDate()) {
                    TextButton(onClick = { start = reported.pickerMillis(); dateChosen = true }) { Text("使用${origin}日期 $reported") }
                } else if (reported != null) {
                    Hint("开学日期与${origin}一致")
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { datePicker = true }) { Text("修改开学日期") }
            }
            val regular = result.courses.count { !it.unscheduled }
            Hint("已排课 $regular 条 · 实践课 ${result.courses.size - regular} 条")
            if (regular == 0) {
                Text("只识别到时间待定的课程，无法导入。请核对学期和课表内容后重试。",
                    color = MaterialTheme.colorScheme.error)
            }
            if (result.skipped > 0) {
                Text("有 ${result.skipped} 条记录缺少有效的课程名、节次或周次，无法导入。请核对课表后重试。",
                    color = MaterialTheme.colorScheme.error)
            }
            val audit = checked
            val empty = calendar.courses.isEmpty() && audit?.ignored.isNullOrEmpty()
            val canSave = !busy && result.canReplace && monday != null && monday in term && audit != null
            val smart = !empty && result.canReplace && sameTerm && monday != null && monday in term && audit != null
            var all by rememberSaveable(result) { mutableStateOf(false) }
            if (audit == null && monday != null) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (smart) {
                val skipped = result.courses.sumOf { it.weekNumbers().size } - audit.filtered.courses.sumOf { it.weekNumbers().size }
                if (skipped > 0) Hint("按本学期的忽略设置跳过 $skipped 次课。可在课表设置中取消忽略。")
                if (audit.uncertain > 0) Hint("有 ${audit.uncertain} 条同名记录无法确认是否已忽略，请核对后再更新。")
                val local = source == "本地文件"
                audit.loss?.let { loss ->
                    LossWarning(loss, review, local, busy) {
                        preview = null
                        if (local) file.launch(arrayOf("text/html", "application/json", "text/plain", "application/xhtml+xml"))
                        else retry++
                    }
                }
                val protect = audit.loss != null && review.protect
                if (audit.filtered.canReplace) {
                    MergePreview(data.current, calendar, audit.filtered, monday, busy, review, moves, protect) { plan, accepted ->
                        save(result, audit, plan, accepted, protect)
                    }
                } else Hint("过滤已忽略的记录后没有可导入的排课。原课表将保留。")
                TextButton(onClick = { all = !all }) {
                    Text(if (all) "收起全部课程" else "查看全部课程")
                }
            } else if (!empty && !sameTerm) {
                Text("与当前课表的学期不一致，无法智能合并。建议新建课表后再导入。",
                    color = MaterialTheme.colorScheme.error)
            }
            if (empty && audit != null) ConflictWarning(audit.overwriteConflicts)
            if (!smart || all) {
                androidx.compose.foundation.lazy.LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 290.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(20.dp)),
                    contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(result.courses.size) { index ->
                        val c = result.courses[index]
                        Column {
                            Text(c.title, fontWeight = FontWeight.SemiBold)
                            Hint(c.summary())
                        }
                    }
                }
            }
            if (empty) ActionButton("确认导入", Icons.Rounded.Check, canSave) { audit?.let { save(result, it) } }
            else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ preview = null }, enabled = !busy) { Text("取消导入") }
                TextButton({ confirmOverwrite = true }, enabled = canSave) {
                    Text("覆盖当前课表", color = if (canSave) MaterialTheme.colorScheme.error else Color.Unspecified)
                }
            }
        }
        val overwrite = checked
        if (confirmOverwrite && overwrite != null) AlertDialog(onDismissRequest = { confirmOverwrite = false },
            title = { Text("覆盖当前课表？") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    overwrite.loss?.let { Text(it.summary, color = MaterialTheme.colorScheme.error) }
                    Text("「${data.current.name}」现有的 ${calendar.courses.size} 条课程记录将全部替换为本次导入的 ${result.courses.size} 条。手动添加或修改的课程也会被覆盖。")
                    if (overwrite.ignored.isNotEmpty()) Text("覆盖会清空本学期的忽略记录，并导入全部课程。")
                    Hint("覆盖前将自动备份，可在课表设置中恢复。")
                    ConflictWarning(overwrite.overwriteConflicts)
                }
            },
            confirmButton = {
                TextButton(onClick = { confirmOverwrite = false; save(result, overwrite) }, enabled = !busy) {
                    Text("确认覆盖", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmOverwrite = false }) { Text("取消") } })
    }
    if (datePicker) CalendarDialog("${term.yearLabel} ${term.semesterLabel}第一周的周一",
        start?.pickerDate() ?: term.pickerMonth, mondayOnly = true, allowed = { it in term },
        close = { datePicker = false }) {
        start = it.pickerMillis()
        dateChosen = true
        datePicker = false
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("导入未完成") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("知道了") } })
    }
}

internal fun readLocalFile(context: Context, uri: Uri): String {
    require(uri.scheme == "content")
    return requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
        val buffer = ByteArray(8192)
        val data = java.io.ByteArrayOutputStream()
        while (true) {
            val length = input.read(buffer)
            if (length < 0) break
            require(data.size() + length <= 4 * 1024 * 1024)
            data.write(buffer, 0, length)
        }
        data.toString("UTF-8")
    }
}

@Composable
internal fun PortalScreen(term: AcademicTerm, onClose: () -> Unit, onPayload: (String, Boolean) -> Unit,
                         campus: CampusQuery? = null, querySignal: Int = 0) {
    val repo = LocalRepo.current
    val activity = requireNotNull(LocalActivity.current)
    var view by remember { mutableStateOf<WebView?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var desktop by rememberSaveable { mutableStateOf(false) }
    var status by remember(attempt) { mutableStateOf(PortalStatus()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view?.onResume()
                Lifecycle.Event.ON_PAUSE -> view?.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val latest by rememberUpdatedState(onPayload)
    val client = remember(attempt) {
        PortalClient(term, repo.vault, { status = it }, { payload, page -> latest(payload, page) }).forCampus(campus)
    }
    LaunchedEffect(querySignal) {
        if (querySignal > 0) view?.let { client.query(it, false) }
    }
    val failed = status.stage == Stage.ERROR
    DisposableEffect(Unit) {
        val window = activity.window
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val secure = window.attributes.flags and flag != 0
        window.addFlags(flag)
        onDispose { if (!secure) window.clearFlags(flag) }
    }
    BackHandler { onClose() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        Row(Modifier.padding(end = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "关闭认证") }
            Column(Modifier.weight(1f)) {
                Text(status.host, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                AnimatedContent(status.hint) { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            if (!status.canRead && status.stage != Stage.QUERY) {
                TextButton(onClick = { desktop = !desktop; attempt++ }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text(if (desktop) "切换手机版" else "切换电脑版", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (status.stage == Stage.QUERY || status.stage == Stage.OPENING) LoadingIndicator(Modifier.size(32.dp))
            else IconButton(onClick = { status = PortalStatus(); attempt++ }) { Icon(Icons.Rounded.Refresh, "重新连接") }
        }
        Spacer(Modifier.height(6.dp))
        if (failed) Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            ActionButton("重新连接", Icons.Rounded.Refresh) { status = PortalStatus(); attempt++ }
        } else {
            val fetching = campus != null && (status.stage == Stage.QUERY || status.stage == Stage.OPENING)
            Box(Modifier.fillMaxWidth().weight(1f)) {
                key(attempt) {
                    AndroidView(factory = { ctx ->
                        PortalViewport(ctx).apply {
                            view = browser
                            whenReady { client.attach(it, desktop) }
                        }
                    }, modifier = Modifier.fillMaxSize().then(if (fetching)
                        Modifier.alpha(0f).clearAndSetSemantics {} else Modifier), onRelease = { viewport ->
                        client.dispose()
                        if (view === viewport.browser) view = null
                        viewport.release()
                    })
                }
                if (fetching) Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                        Icon(if (campus.rooms == null) Icons.Rounded.Timer else Icons.Rounded.MeetingRoom,
                            null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(campus.title, style = MaterialTheme.typography.headlineSmall)
                        Text(campus.rooms?.label ?: term.label, style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(Modifier.fillMaxWidth(.76f))
                        Hint(status.hint)
                        TextButton(onClick = onClose) { Text("取消查询") }
                    }
                }
            }
            if (campus == null && status.canRead) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { view?.let(client::openTimetable) }) { Text("打开课表页") }
                TextButton(onClick = { view?.let { client.query(it, false) } },
                    enabled = status.stage != Stage.QUERY) { Text("重新查询") }
                Button(onClick = { view?.let { client.query(it) } }) { Text("读取本页") }
            }
        }
    }
}

@Composable
fun AccountSettings(showSession: Boolean = false) {
    val repo = LocalRepo.current
    val vault = repo.vault
    val status by vault.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var show by remember { mutableStateOf(false) }
    var resetSession by remember { mutableStateOf(false) }
    val summary = when (status) {
        LoginStatus.EMPTY -> "未开启 · 可直接在学校页面登录"
        LoginStatus.ENABLED -> "已开启 · 仅填入学校账号登录页"
        LoginStatus.PAUSED -> "已暂停 · 账号已加密保存在本机"
        LoginStatus.UNAVAILABLE -> "无法读取已保存的信息，请重新设置"
        LoginStatus.LOADING -> "正在读取本机设置"
    }
    val saved = status == LoginStatus.ENABLED || status == LoginStatus.PAUSED
    SettingRow(Icons.Rounded.Lock, "自动填入账号和密码", summary, onClick = { if (status != LoginStatus.LOADING) show = true }) {
        if (saved) Switch(status == LoginStatus.ENABLED, onCheckedChange = { scope.launch { vault.setEnabled(it) } })
        else Icon(Icons.Rounded.ChevronRight, null)
    }
    if (showSession) {
        SettingRow(Icons.Rounded.ManageAccounts, "清除网页登录状态", "更换账号或认证反复跳转时使用",
            onClick = { resetSession = true })
    }
    if (resetSession) AlertDialog(
        onDismissRequest = { resetSession = false },
        title = { Text("清除网页登录状态？") },
        text = { Text("将退出教务和缴费平台，清除考试缓存并暂停自动填入。已导入课程、宿舍、电量记录和保存的账号会保留。") },
        confirmButton = {
            TextButton(onClick = {
                resetSession = false
                scope.launch {
                    if (!vault.clearSession()) {
                        Toast.makeText(context, "无法清除考试缓存并暂停自动填入，请重试", Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    WebStorage.getInstance().deleteAllData()
                    CookieManager.getInstance().removeAllCookies {
                        Toast.makeText(context, "网页登录状态已清除", Toast.LENGTH_SHORT).show()
                    }
                }
            }) { Text("清除") }
        },
        dismissButton = { TextButton(onClick = { resetSession = false }) { Text("取消") } }
    )
    if (show) {
        var user by remember { mutableStateOf("") }
        val password = remember { TextFieldState() }
        var saving by remember { mutableStateOf(false) }
        AlertDialog(properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            onDismissRequest = { show = false }, title = { Text("学校账号") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Hint("加密保存在这台设备，仅在学校统一认证的密码表单中填入。登录和多因子验证仍需你操作。")
                    Hint("保存或删除账号会清除考试缓存。切换账号前，请先在设置中清除网页登录状态。")
                    EditorField(user, "学号", Modifier.fillMaxWidth()) { user = it }
                    OutlinedSecureTextField(password, Modifier.fillMaxWidth(),
                        label = { Text("密码") }, textObfuscationMode = TextObfuscationMode.Hidden,
                        shape = RoundedCornerShape(18.dp))
                    if (saved || status == LoginStatus.UNAVAILABLE) TextButton(onClick = {
                        scope.launch {
                            if (vault.forget()) show = false
                            else Toast.makeText(context, "账号未能清除，请重试", Toast.LENGTH_LONG).show()
                        }
                    }) { Text("清除已保存的账号", color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !saving && user.isNotBlank() && password.text.isNotEmpty(), onClick = {
                    saving = true
                    scope.launch {
                        if (vault.save(user, password.text.toString())) show = false
                        else Toast.makeText(context, "无法使用本机加密存储，请在学校页面手动登录", Toast.LENGTH_LONG).show()
                        saving = false
                    }
                }) { Text("保存并开启") }
            }, dismissButton = { TextButton(onClick = { show = false }) { Text("取消") } })
    }
}
