package com.example.ntuschedule

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ntuschedule.ui.theme.ink
import kotlinx.coroutines.launch

/** The surface follows the source shape. Fit the details uniformly so text never
 * stretches or gets cut off by the edges of a narrow cell during the transition. */
@Composable
fun CourseDetails(hit: CourseHit, readOnly: Boolean, onClose: () -> Unit, onEdit: (Course) -> Unit) {
    val scope = rememberCoroutineScope()
    val travel = remember { Animatable(0f) }
    val foreground = rememberGraphicsLayer()
    var offset by remember { mutableStateOf(Offset.Zero) }
    var styling by remember { mutableStateOf<Course?>(null) }
    var closing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(Rect.Zero) }
    val group = hit.group
    val date = hit.date
    val palette = LocalSchedule.current.palette
    val bells = LocalSchedule.current.bells
    val origin = hit.origin
    val cardPath = remember { Path() }
    val transform = !LocalSchedule.current.options.reduceMotion && !origin.bounds.isEmpty
    DisposableEffect(origin) {
        onDispose { origin.foreground = null }
    }
    suspend fun move(expand: Boolean) {
        val end = if (expand) 1f else 0f
        if (transform) {
            origin.foreground = foreground
            val duration = if (expand) 390 else 335
            val remaining = kotlin.math.abs(end - travel.value)
            travel.animateTo(end, tween((duration * remaining).toInt(),
                easing = CubicBezierEasing(.30f, .06f, .22f, 1f)))
        } else {
            travel.animateTo(end, tween(125))
        }
    }
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(target != Rect.Zero, closing) {
        if (target != Rect.Zero && !closing) move(true)
    }
    fun close(after: () -> Unit = onClose) {
        if (closing) return
        closing = true
        scope.launch {
            move(false)
            origin.foreground = null
            after()
        }
    }
    BackHandler { close() }
    Box(Modifier.fillMaxSize().semantics { isTraversalGroup = true; paneTitle = "课程详情" }
        .onGloballyPositioned { offset = it.positionInRoot() }
        .drawWithContent {
            if (target.isEmpty) return@drawWithContent
            val p = travel.value.coerceIn(0f, 1f)
            drawRect(colors.scrim.copy(alpha = .41f * p))
            if (transform) {
                drawCourseTransform(origin, target, offset, colors.surface, p, cardPath)
            } else {
                drawRoundRect(colors.surface, target.topLeft - offset, target.size, CornerRadius(detailRadius.toPx()), alpha = p)
                drawContent()
            }
        }, contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null, onClickLabel = "关闭详情") { close() })
        Box(Modifier.safeDrawingPadding().padding(20.dp)) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().wrapContentHeight()
                .onGloballyPositioned { target = it.boundsInRoot() }
                .graphicsLayer {
                    val p = travel.value.coerceIn(0f, 1f)
                    if (transform && !target.isEmpty) {
                        val frame = lerp(origin.fullBounds, target, p)
                        alpha = smoothStep(.38f, .90f, p)
                        scaleX = minOf(1f, frame.width / target.width, frame.height / target.height)
                        scaleY = scaleX
                        translationX = frame.center.x - target.center.x
                        translationY = frame.center.y - target.center.y
                    } else {
                        alpha = p
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onTap = {}) }
                .verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (group.conflict) "${group.allCourses.size} 门课程时间冲突" else "课程详情",
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        color = if (group.conflict) colors.error else colors.onSurfaceVariant)
                    IconButton(onClick = { close() }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Close, "关闭详情")
                    }
                }
                group.allCourses.forEach { original ->
                    val course = if (readOnly) original else LocalSchedule.current.calendar.courses.find { it.id == original.id } ?: original
                    val ink = ink(course.colorIndex, palette)
                    Column(Modifier.fillMaxWidth().background(ink.paper, RoundedCornerShape(24.dp)).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(course.title, Modifier.weight(1f), fontWeight = FontWeight.Bold, color = ink.text,
                                fontSize = 23.sp, lineHeight = 29.sp)
                            SubjectMark(course.colorIndex, ink, Modifier.size(36.dp))
                        }
                        CompositionLocalProvider(LocalContentColor provides ink.text) {
                            if (!course.unscheduled) {
                                DetailLine(Icons.Rounded.Schedule, "${date.shortDate}  星期${date.dayLabel}\n${bells.start(course, date)} – ${bells.end(course, date)}  ·  ${course.periodLabel}")
                            } else DetailLine(Icons.Rounded.Schedule, "实践课程，时间待定")
                            DetailLine(Icons.Rounded.LocationOn, course.room)
                            DetailLine(Icons.Rounded.Person, course.teacher)
                            DetailLine(Icons.Rounded.DateRange, course.weekNumbers().weekLabel())
                        }
                    }
                    if (!readOnly) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { styling = course }) {
                                Icon(Icons.Rounded.Palette, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("简称与配色")
                            }
                            TextButton(onClick = { close { onEdit(course) } }) {
                                Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("编辑课程")
                            }
                        }
                    }
                }
            }
        }
    }
    styling?.let { course -> SubjectSheet(course) { styling = null } }
}

@Composable
private fun DetailLine(icon: ImageVector, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, lineHeight = 21.sp)
    }
}
