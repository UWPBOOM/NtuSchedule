package com.example.ntuschedule

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class PreviewOrigin {
    var bounds by mutableStateOf(Rect.Zero)
}

internal fun Modifier.previewOrigin(origin: PreviewOrigin): Modifier =
    onGloballyPositioned { origin.bounds = it.boundsInRoot() }

/** A clean editor uses the NavHost's predictive reveal. Only a draft that
 * needs confirmation takes over the gesture. Cancellation never discards it. */
@Composable
internal fun Modifier.editorBack(full: Boolean, dirty: Boolean, confirm: () -> Unit): Modifier {
    val progress = remember { Animatable(0f) }
    var edge by remember { mutableIntStateOf(1) }
    val finger = remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val reduced = LocalSchedule.current.options.reduceMotion
    val motion = MaterialTheme.motionScheme
    PredictiveBackHandler(enabled = dirty && !full) { events ->
        try {
            events.collect { e ->
                edge = if (e.swipeEdge == BackEventCompat.EDGE_RIGHT) -1 else 1
                finger.floatValue = e.touchY
                progress.snapTo(e.progress.coerceIn(0f, 1f))
            }
            confirm()
        } catch (_: CancellationException) {
            // Return to this exact draft on cancellation.
        } finally {
            scope.launch { progress.animateTo(0f, motion.fastEffectsSpec()) }
        }
    }
    if (!dirty) return if (full) clearAndSetSemantics { } else this
    fun reveal(): Float {
        val remaining = 1f - progress.value.coerceIn(0f, 1f)
        return 1f - remaining * remaining
    }
    if (!reduced) {
        // The OS already draws its own arrow at the finger. Place the draft
        // indicator beside the exposed edge, away from the gesture affordance.
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clearAndSetSemantics { }) {
            val screenHeight = maxHeight
            Icon(Icons.Rounded.EditNote, null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(if (edge == 1) Alignment.CenterStart else Alignment.CenterEnd)
                    .size(28.dp).graphicsLayer {
                        val gap = 72.dp.toPx() * reveal()
                        val y = finger.floatValue
                        val height = screenHeight.toPx()
                        val away = if (y > height * .58f) -106.dp.toPx() else 106.dp.toPx()
                        translationY = (y + away).coerceIn(height * .18f, height * .82f) - height / 2
                        translationX = edge * (gap - size.width) / 2
                        alpha = ((gap / size.width - 1f) * 1.4f).coerceIn(0f, 1f)
                    })
        }
    }
    return graphicsLayer {
        if (!reduced) {
            val p = reveal()
            translationX = edge * 72.dp.toPx() * p
            clip = p > 0f
            if (clip) {
                shape = RoundedCornerShape((28 * p).dp)
                shadowElevation = 6.dp.toPx() * p
            }
        } else alpha = 1f - progress.value * .16f
    }.then(if (full) Modifier.clearAndSetSemantics { } else Modifier)
}

/** Grow a rounded window from the actual mini timetable, keeping type and
 * course cells at native size. The same timeline runs backwards under the finger. */
@Composable
internal fun EditorPreview(
    expanded: Boolean, origin: PreviewOrigin, collapse: () -> Unit, content: @Composable () -> Unit
) {
    val fraction = remember { Animatable(if (expanded) 1f else 0f) }
    var mounted by remember { mutableStateOf(expanded) }
    val reduced = LocalSchedule.current.options.reduceMotion
    val scope = rememberCoroutineScope()
    val motion = MaterialTheme.motionScheme
    LaunchedEffect(expanded) {
        if (expanded) mounted = true
        fraction.animateTo(if (expanded) 1f else 0f, tween(
            if (reduced) 135 else if (expanded) 415 else 330, easing = FastOutSlowInEasing
        ))
        if (!expanded) mounted = false
    }
    if (!expanded && !mounted) return
    PredictiveBackHandler(enabled = expanded) { events ->
        try {
            val start = fraction.value
            events.collect { event ->
                fraction.snapTo(start * (1f - event.progress.coerceIn(0f, 1f)))
            }
            collapse()
        } catch (_: CancellationException) {
            scope.launch { fraction.animateTo(1f, motion.fastSpatialSpec()) }
        }
    }
    val path = remember { Path() }
    val scrim = MaterialTheme.colorScheme.scrim
    val surface = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxSize().drawWithContent {
        val p = fraction.value.coerceIn(0f, 1f)
        if (p >= 1f || reduced || origin.bounds.isEmpty) {
            drawContent()
        } else if (p > 0f) {
            val b = origin.bounds
            val t = 1f - p
            val clip = Rect(b.left * t, b.top * t, size.width + (b.right - size.width) * t,
                size.height + (b.bottom - size.height) * t)
            drawRect(scrim, alpha = .09f * p)
            path.reset()
            path.addRoundRect(RoundRect(clip, CornerRadius(22.dp.toPx() * t)))
            clipPath(path) {
                drawRect(surface, alpha = (p * 5f).coerceAtMost(1f))
                this@drawWithContent.drawContent()
            }
        }
    }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            val p = fraction.value.coerceIn(0f, 1f)
            alpha = if (reduced) p else ((p - .08f) / .76f).coerceIn(0f, 1f)
            if (!reduced) translationY = (1f - p) * 32.dp.toPx()
        }) { content() }
    }
}
