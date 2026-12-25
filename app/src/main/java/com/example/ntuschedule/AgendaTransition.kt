package com.example.ntuschedule

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/** An agenda card lends its foreground to the detail overlay during a transform.
 * Keep the background separate so custom opacity and radius survive the round trip. */
class AgendaOrigin internal constructor(
    internal val color: Color, internal val shape: RoundedCornerShape, internal val foreground: GraphicsLayer
) {
    internal var bounds = Rect.Zero
    internal var fullBounds = Rect.Zero
    internal var lifted by mutableStateOf(false)
    internal fun hit(course: Course, date: LocalDate) =
        CourseHit(ConflictGroup(course, listOf(course)), date, bounds, this)
}

@Composable
internal fun rememberAgendaOrigin(color: Color, radius: Dp) =
    rememberAgendaOrigin(color, RoundedCornerShape(radius))

@Composable
internal fun rememberAgendaOrigin(color: Color, shape: RoundedCornerShape): AgendaOrigin {
    val foreground = rememberGraphicsLayer()
    return remember(color, shape, foreground) { AgendaOrigin(color, shape, foreground) }
}

internal fun Modifier.agendaSurface(origin: AgendaOrigin): Modifier =
    onGloballyPositioned {
        origin.bounds = it.boundsInRoot()
        origin.fullBounds = Rect(it.positionInRoot(), it.size.toSize())
    }
        .clip(origin.shape)
        .drawWithContent {
            if (origin.lifted) {
                // Only the tapped card needs recording, and only while details are open.
                origin.foreground.record { this@drawWithContent.drawContent() }
            } else {
                drawRect(origin.color)
                drawContent()
            }
        }

/** The same outline clips both layers, including the small inside corners of grouped rows. */
internal fun DrawScope.agendaFrame(origin: AgendaOrigin, start: Rect, frame: Rect, fraction: Float): RoundRect {
    val outline = origin.shape.createOutline(start.size, layoutDirection, this)
    val from = (outline as? Outline.Rounded)?.roundRect
    val end = 32.dp.toPx()
    fun corner(value: CornerRadius?): CornerRadius {
        val initial = value?.x ?: 0f
        return CornerRadius(initial + (end - initial) * fraction)
    }
    return RoundRect(frame, corner(from?.topLeftCornerRadius), corner(from?.topRightCornerRadius),
        corner(from?.bottomRightCornerRadius), corner(from?.bottomLeftCornerRadius))
}

internal fun DrawScope.drawAgendaTransform(
    origin: AgendaOrigin, start: Rect, target: Rect, surface: Color, fraction: Float, path: Path
) {
    val t = fraction.coerceIn(0f, 1f)
    val rect = androidx.compose.ui.geometry.lerp(start, target, t)
    path.reset()
    path.addRoundRect(agendaFrame(origin, start, rect, t))
    val tint = t * t * (3f - 2f * t)
    drawPath(path, lerp(origin.color, surface, tint))

    // Retain the actual glyphs, icon, border and progress bar at native scale.
    // The same fraction restores them on the way back, before the overlay leaves.
    val layer = origin.foreground
    if (t >= .62f || layer.isReleased) return
    val fade = ((t - .04f) / .58f).coerceIn(0f, 1f)
    layer.alpha = 1f - fade * fade * (3f - 2f * fade)
    clipPath(path) {
        val clipped = origin.fullBounds.topLeft - start.topLeft
        val offset = rect.center - start.center + start.topLeft + clipped * (1f - t)
        translate(offset.x, offset.y) { drawLayer(layer) }
    }
}
