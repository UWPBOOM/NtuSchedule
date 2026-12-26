package com.example.ntuschedule

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ntuschedule.ui.theme.LocalNight
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun HomeDrawer(
    state: DrawerState, term: Term, today: LocalDate,
    onElectricity: () -> Unit, onExams: () -> Unit, onRooms: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit = {}) {
        scope.launch {
            state.close()
            if (state.isClosed) then()
        }
    }

    ModalNavigationDrawer(
        drawerState = state,
        // Keep horizontal drags on the agenda and week pagers until the menu is opened.
        gesturesEnabled = state.isOpen,
        drawerContent = {
            val sky = if (LocalNight.current) Color(0xFF1C2854) else Color(0xFFDCEAFF)
            val width = (LocalWindowInfo.current.containerDpSize.width * .84f).coerceAtMost(336.dp)
            val end = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else 0f
            ModalDrawerSheet(
                drawerState = state,
                modifier = Modifier.width(width).graphicsLayer {
                    // Material stretches only the sheet's backing on spring overshoot. Keep
                    // the illustration and the menu flush with the leading edge as well.
                    val offset = state.currentOffset
                    transformOrigin = TransformOrigin(end, .5f)
                    scaleX = if (offset > 0f && size.width > 0f) 1f + offset.roundToInt() / size.width else 1f
                },
                drawerContainerColor = sky, windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top)
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Bottom))) {
                    // Keep the term at the foot of a tall drawer and within reach on short screens.
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)) {
                        DrawerHeader(sky, term, today) { close() }
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DrawerLink("课程表", Icons.Outlined.CalendarMonth, selected = true) { close() }
                            DrawerLink("考试安排", Icons.Outlined.AssignmentTurnedIn) { close(onExams) }
                            DrawerLink("空闲教室", Icons.Outlined.MeetingRoom) { close(onRooms) }
                            DrawerLink("宿舍电量", Icons.Outlined.Bolt) { close(onElectricity) }
                        }
                        Spacer(Modifier.weight(1f))
                        DrawerTerm(term)
                    }
                }
            }
        }
    ) {
        Box(Modifier.fillMaxSize(), content = content)
    }
}

internal fun Term.drawerDate(today: LocalDate): String {
    val week = when {
        today < start -> "尚未开学"
        today > lastDay -> "学期已结束"
        else -> "第 ${week(today)} 周"
    }
    return "$week  ·  ${today.monthValue} 月 ${today.dayOfMonth} 日"
}

@Composable
private fun DrawerHeader(sky: Color, term: Term, today: LocalDate, close: () -> Unit) {
    val night = LocalNight.current
    val ink = if (night) Color(0xFFE8EDFF) else Color(0xFF1A284D)
    val accent = if (night) Color(0xFFBAC6FF) else Color(0xFF344688)
    val horizon = if (night) Color(0xFF95657E) else Color(0xFFFFDBB0)
    val middle = if (night) Color(0xFF374381) else Color(0xFFEFF3FF)
    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to sky, .48f to middle, .84f to horizon))) {
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(buildAnnotatedString {
                append("Easier")
                withStyle(SpanStyle(color = accent)) { append("NTU") }
            }, modifier = Modifier.weight(1f).semantics { heading() }, color = ink,
                fontWeight = FontWeight.Bold, letterSpacing = (-1.3).sp, maxLines = 1,
                autoSize = TextAutoSize.StepBased(14.sp, 34.sp, 1.sp))
            FilledIconButton(onClick = close, colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (night) Color(0x80111D44) else Color(0xA0FFFFFF), contentColor = ink
            )) { Icon(Icons.Rounded.Close, "关闭侧栏", Modifier.size(21.dp)) }
        }
        Text(term.drawerDate(today), modifier = Modifier.padding(horizontal = 22.dp),
            style = MaterialTheme.typography.labelLarge,
            color = if (night) Color(0xFFBBC8E7) else Color(0xFF485879))
        CampusIllustration(night)
    }
}

@Composable
private fun DrawerLink(label: String, icon: ImageVector, selected: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    NavigationDrawerItem(
        modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
        label = { Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) },
        icon = { Icon(icon, null, Modifier.padding(horizontal = 4.dp)) },
        badge = if (selected) {
            { Box(Modifier.padding(end = 4.dp).size(7.dp).background(colors.onPrimary, CircleShape)) }
        } else null,
        selected = selected, onClick = onClick,
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = colors.primary, selectedIconColor = colors.onPrimary,
            selectedTextColor = colors.onPrimary, unselectedContainerColor = Color.Transparent,
            unselectedIconColor = colors.onSurface, unselectedTextColor = colors.onSurface
        )
    )
}

@Composable
private fun DrawerTerm(term: Term) {
    val semester = AcademicTerm.at(term.start)
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(Icons.Outlined.School, null, Modifier.size(19.dp), tint = color)
        Text("${semester.yearLabel} 学年 · ${semester.semesterLabel}", style = MaterialTheme.typography.bodySmall,
            color = color)
    }
}
