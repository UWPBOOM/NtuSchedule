package com.example.ntuschedule

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.LocalDate

internal data class RoomResult(val query: CampusQuery, val rooms: List<CampusRoom>, val updated: Long)

internal class RoomLookup : ViewModel() {
    var request by mutableStateOf<CampusQuery?>(null)
    var result by mutableStateOf<RoomResult?>(null)
}

@Composable
internal fun RoomScreen(back: () -> Unit) {
    val school = LocalSchedule.current
    val now = rememberScheduleClock().atCampus()
    val today = now.toLocalDate()
    val profile = school.calendar.term
    val current = AcademicTerm.at(today)
    val start = profile.start.takeIf { AcademicTerm.at(it) == current } ?: current.knownMonday
    val slot = (1..PERIODS).firstOrNull { school.bells.period(today, it).end > now.toLocalTime() }
    val day = if (slot == null) today.plusDays(1) else today
    val week = start?.let { Term(it).week(day).coerceIn(1, MAX_WEEKS) } ?: 1
    val lookup: RoomLookup = viewModel()
    val initial = lookup.request ?: remember {
        CampusQuery(current, RoomFilter(week, day.dayOfWeek.value, slot ?: 1,
            slot ?: 1, "啬园校区", "全部"))
    }
    var browsing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    val resultState = rememberSaveableStateHolder()
    fun connect(request: CampusQuery) {
        lookup.request = request
        editing = false
        browsing = true
    }
    if (browsing) {
        PortalScreen(initial.term, { browsing = false }, { raw, _ ->
            lookup.result = RoomResult(initial, CampusRoom.read(raw), System.currentTimeMillis())
            browsing = false
        }, initial)
        return
    }
    val found = lookup.result
    if (found == null) {
        Page("空闲教室", back) {
            RoomSearch(search) { search = it }
            RoomOptions(initial, profile.start, ::connect)
        }
    } else {
        if (editing) Sheet({ editing = false }) {
            SheetTitle("查询条件")
            RoomOptions(initial, profile.start, ::connect)
        }
        // A login page temporarily replaces this screen. Keep local capacity and
        // access filters when the user finishes or cancels authentication.
        resultState.SaveableStateProvider("rooms") {
            RoomResults(found, search, { search = it }, { editing = true }, { connect(found.query) }, back)
        }
    }
}

@Composable
private fun RoomSearch(search: String, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(value = search, onValueChange = { change(it.take(64)) }, singleLine = true,
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp),
        label = { Text("搜索教室") }, placeholder = { Text("楼名、楼号、教室名或编号") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            if (search.isNotEmpty()) IconButton({ change("") }) { Icon(Icons.Rounded.Close, "清空搜索") }
        }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
}

@Composable
private fun RoomOptions(initial: CampusQuery, profileStart: LocalDate, connect: (CampusQuery) -> Unit) {
    val filter = requireNotNull(initial.rooms)
    val bells = LocalSchedule.current.bells
    var year by rememberSaveable { mutableIntStateOf(initial.term.year) }
    var semester by rememberSaveable { mutableIntStateOf(initial.term.semester) }
    val term = AcademicTerm(year, semester)
    var campus by rememberSaveable { mutableStateOf(filter.campus) }
    var category by rememberSaveable { mutableStateOf(filter.category) }
    var week by rememberSaveable { mutableIntStateOf(filter.week) }
    var day by rememberSaveable { mutableIntStateOf(filter.day) }
    var first by rememberSaveable { mutableIntStateOf(filter.first) }
    var last by rememberSaveable { mutableIntStateOf(filter.last) }
    var range by rememberSaveable { mutableStateOf(false) }
    val monday = profileStart.takeIf { AcademicTerm.at(it) == term } ?: term.knownMonday
    val date = monday?.let { Term(it).day(week, day) }
    Hint("可只输部分名称或号码，忽略大小写、空格和连字符。", Modifier.padding(vertical = 6.dp))
    TermControl(term) { year = it.year; semester = it.semester; week = 1 }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("啬园校区", "启秀校区", "启东校区").forEach { name ->
            FilterChip(campus == name, { campus = name }, { Text(name) })
        }
    }
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ week-- }, enabled = week > 1) { Icon(Icons.Rounded.Remove, "上一周") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("第 $week 周", style = MaterialTheme.typography.titleMedium)
                    if (date != null) Text("${date.shortDate} · 周${date.dayLabel}", style = MaterialTheme.typography.bodySmall)
                }
                IconButton({ week++ }, enabled = week < MAX_WEEKS) { Icon(Icons.Rounded.Add, "下一周") }
            }
            RoomButtons(7, day..day, { "一二三四五六日"[it - 1].toString() }) { day = it }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            Text(if (first == last) "第 $first 节" else "第 $first–$last 节",
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            if (date != null) Text("${bells.period(date, first).start} – ${bells.period(date, last).end}",
                style = MaterialTheme.typography.bodyMedium)
            Hint(if (range) "再点结束节选多节，或直接查询单节。" else "点起始节，再点结束节可选连续多节。")
            repeat(2) { row ->
                RoomButtons(6, first..last, { it.toString() }, row * 6) { n ->
                    if (range) {
                        last = maxOf(first, n)
                        first = minOf(first, n)
                    } else {
                        first = n
                        last = n
                    }
                    range = !range
                }
            }
        }
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(Icons.Rounded.MeetingRoom, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("场地类别 · $category")
            Icon(Icons.Rounded.ArrowDropDown, null)
        }
        DropdownMenu(expanded, { expanded = false }) {
            listOf("全部", "多媒体教室", "普通教室", "智慧多媒体", "机房", "语音教室", "制图教室", "阅览室").forEach {
                DropdownMenuItem(text = { Text(it) }, onClick = { category = it; expanded = false })
            }
        }
    }
    ActionButton("查询空闲教室", Icons.Rounded.Search) {
        connect(CampusQuery(term, RoomFilter(week, day, first, last, campus, category)))
    }
    Hint("按教务周次和星期查询。结果反映排课情况，实际开放以现场为准。", Modifier.padding(top = 6.dp))
}

@Composable
private fun RoomButtons(count: Int, selected: IntRange, label: (Int) -> String, offset: Int = 0, pick: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { index ->
            val value = index + 1 + offset
            val active = value in selected
            Surface(selected = active, onClick = { pick(value) }, modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                shape = RoundedCornerShape(if (active) 22.dp else 13.dp),
                color = if (active) colors.primary else colors.surfaceContainerHighest) {
                Box(contentAlignment = Alignment.Center) {
                    Text(label(value), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
internal fun RoomResults(
    found: RoomResult, search: String, change: (String) -> Unit,
    edit: () -> Unit, refresh: () -> Unit, back: () -> Unit
) {
    val filter = requireNotNull(found.query.rooms)
    var restricted by rememberSaveable { mutableStateOf(false) }
    var large by rememberSaveable { mutableStateOf(false) }
    val rooms = remember(found, search, restricted, large) {
        val query = RoomSearchKey(search)
        found.rooms.filter { (restricted || !it.restricted) && (!large || (it.seats ?: 0) >= 50) && it.matches(query) }
    }
    val hidden = found.rooms.count { it.restricted }
    val typing = WindowInsets.isImeVisible
    Scaffold(topBar = {
        TopAppBar(title = { Text("空闲教室", fontWeight = FontWeight.SemiBold) },
            navigationIcon = { IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
            actions = {
                IconButton(refresh) { Icon(Icons.Rounded.Refresh, "刷新教室") }
                FilledTonalIconButton(edit) { Icon(Icons.Rounded.Tune, "修改条件") }
            })
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 18.dp)) {
                RoomSearch(search, change)
                key(found.query, search, large, restricted, typing) {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(bottom = 20.dp)) {
                        item {
                            Column {
                                if (!typing) Surface(onClick = edit, shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(filter.label, style = MaterialTheme.typography.titleSmall)
                                            Text("${found.query.term.label} · ${filter.category}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Icon(Icons.Rounded.ExpandMore, "更改时间和校区")
                                    }
                                }
                                if (!typing) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(large, { large = !large }, { Text("50 座及以上") })
                                    if (hidden > 0) FilterChip(restricted, { restricted = !restricted }, { Text("含受限场地 $hidden") })
                                }
                                Text("${rooms.size} 间 · ${campusStamp(found.updated)} 查询 · 以现场为准",
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(8.dp))
                                if (rooms.isEmpty()) {
                                    Hint(if (found.rooms.isEmpty()) "该时段没有查询到空闲场地，请更换时间或类别。"
                                        else "没有匹配的教室，试试只输入楼号，或放宽筛选条件。")
                                    TextButton(edit) { Text("调整查询条件") }
                                }
                            }
                        }
                        itemsIndexed(rooms) { index, room ->
                            Surface(shape = groupShape(index, rooms.size), color = MaterialTheme.colorScheme.surfaceContainer) {
                                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(room.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(listOf(room.building, room.category).filter(String::isNotBlank).joinToString(" · "),
                                            style = MaterialTheme.typography.bodyMedium)
                                        if (room.note.isNotBlank() || room.restricted) Text(room.note.ifBlank { "受限场地" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (room.restricted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    room.seats?.let { Text("$it 座", color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.titleSmall) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
