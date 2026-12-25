package com.example.ntuschedule

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ntuschedule.ui.theme.ink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Grow the surface from the tapped cell. Only the surface changes proportions,
 * so the detail text never stretches even when the source is a narrow grid cell. */
@Composable
fun CourseDetails(hit: CourseHit, readOnly: Boolean, onClose: () -> Unit, onEdit: (Course) -> Unit) {
    val scope = rememberCoroutineScope()
    val motion = MaterialTheme.motionScheme
    val travel = remember { Animatable(0f) }
    val opacity = remember { Animatable(0f) }
    var styling by remember { mutableStateOf<Course?>(null) }
    var closing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(Rect.Zero) }
    val group = hit.group
    val date = hit.date
    val palette = LocalSchedule.current.palette
    val bells = LocalSchedule.current.bells
    val origin = hit.agenda
    val source = ink(group.mainCourse.colorIndex, palette).paper
    val cardPath = remember { Path() }
    val detailPath = remember { Path() }
    val reduced = LocalSchedule.current.options.reduceMotion
    val agendaMotion = origin != null && !reduced && !hit.bounds.isEmpty
    DisposableEffect(origin) {
        onDispose { origin?.lifted = false }
    }
    suspend fun CoroutineScope.move(expand: Boolean) {
        val end = if (expand) 1f else 0f
        if (agendaMotion) {
            origin.lifted = true
            val duration = if (expand) 390 else 335
            val remaining = kotlin.math.abs(end - travel.value)
            travel.animateTo(end, tween((duration * remaining).toInt(),
                easing = CubicBezierEasing(.30f, .06f, .22f, 1f)))
        } else if (origin != null) {
            travel.snapTo(1f)
            opacity.animateTo(end, tween(125))
        } else {
            // Keep the existing weekly cell transform independent of agenda styling.
            launch { opacity.animateTo(end, if (expand) motion.defaultEffectsSpec() else motion.fastEffectsSpec()) }
            travel.animateTo(end, if (expand) motion.defaultSpatialSpec() else motion.fastSpatialSpec())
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
            origin?.lifted = false
            after()
        }
    }
    BackHandler { close() }
    Box(Modifier.fillMaxSize().semantics { isTraversalGroup = true; paneTitle = "课程详情" },
        contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null, onClickLabel = "关闭详情") { close() }
            .drawBehind {
                val p = travel.value.coerceIn(0f, 1.035f)
                if (target.isEmpty) return@drawBehind
                if (origin != null) {
                    val amount = if (agendaMotion) p else opacity.value
                    drawRect(colors.scrim.copy(alpha = .41f * amount))
                    if (agendaMotion && origin.lifted) {
                        drawAgendaTransform(origin, hit.bounds, target, colors.surface, p, cardPath)
                    } else if (!agendaMotion) {
                        drawRoundRect(colors.surface, target.topLeft, target.size, CornerRadius(32.dp.toPx()), alpha = amount)
                    }
                    return@drawBehind
                }
                drawRect(colors.scrim.copy(alpha = .41f * opacity.value))
                val start = hit.bounds.takeUnless { it.isEmpty } ?: target
                val width = start.width + (target.width - start.width) * p
                val height = start.height + (target.height - start.height) * p
                val center = start.center + (target.center - start.center) * p
                drawRoundRect(lerp(source, colors.surface, opacity.value),
                    Offset(center.x - width / 2, center.y - height / 2), Size(width, height),
                    CornerRadius((14f + 18f * p).dp.toPx()))
            })
        Box(Modifier.safeDrawingPadding().padding(20.dp)) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().wrapContentHeight()
                .onGloballyPositioned { target = it.boundsInRoot() }
                .graphicsLayer {
                    if (agendaMotion) {
                        val p = travel.value.coerceIn(0f, 1f)
                        val fade = ((p - .38f) / .54f).coerceIn(0f, 1f)
                        alpha = fade * fade * (3f - 2f * fade)
                        translationX = (hit.bounds.center.x - target.center.x) * (1f - p)
                        translationY = (hit.bounds.center.y - target.center.y) * (1f - p)
                    } else {
                        alpha = ((travel.value - .48f) / .5f).coerceIn(0f, 1f) * opacity.value
                        translationY = (1f - travel.value) * 34.dp.toPx()
                    }
                }
                .drawWithContent {
                    val p = travel.value.coerceIn(0f, 1f)
                    if (!agendaMotion || p >= 1f) drawContent()
                    else if (p > .38f) {
                        val frame = androidx.compose.ui.geometry.lerp(hit.bounds, target, p)
                        val local = Rect(center - frame.size.center, frame.size)
                        detailPath.reset()
                        detailPath.addRoundRect(agendaFrame(origin, hit.bounds, local, p))
                        clipPath(detailPath) { this@drawWithContent.drawContent() }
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
