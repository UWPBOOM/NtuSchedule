package com.example.ntuschedule

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.ceil

internal val detailRadius = 32.dp

internal fun smoothStep(start: Float, end: Float, value: Float): Float {
    val p = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return p * p * (3f - 2f * p)
}

internal data class CourseSurface(
    val color: Color, val shape: RoundedCornerShape, val border: BorderStroke?, val stripe: BorderStroke?
)

/** One stable owner per clickable card, even if the user changes the subject color in details. */
class CourseOrigin internal constructor(surface: State<CourseSurface>) {
    internal val surface by surface
    internal var bounds = Rect.Zero
    internal var fullBounds = Rect.Zero
    internal var foreground by mutableStateOf<GraphicsLayer?>(null)
    internal val lifted get() = foreground != null
    internal fun hit(course: Course, date: LocalDate) =
        CourseHit(ConflictGroup(course, listOf(course)), date, this)
}

@Composable
internal fun Modifier.courseSurface(
    color: Color, shape: RoundedCornerShape, border: BorderStroke? = null, stripe: BorderStroke? = null,
    open: ((CourseOrigin) -> Unit)? = null
): Modifier {
    val surface = CourseSurface(color, shape, border, stripe)
    val origin = if (open == null) null else {
        val current = rememberUpdatedState(surface)
        remember { CourseOrigin(current) }
    }
    return then(if (origin == null) Modifier else Modifier.onGloballyPositioned {
        origin.bounds = it.boundsInRoot()
        origin.fullBounds = it.findRootCoordinates().localBoundingBoxOf(it, clipBounds = false)
    }).drawWithCache {
        val rect = Rect(Offset.Zero, size)
        val frame = surface.frame(rect, rect, 0f, this, layoutDirection)
        val path = Path().apply { addRoundRect(frame) }
        onDrawWithContent {
            val layer = origin?.foreground
            if (layer != null) {
                // Only the text, marks and press feedback travel at their original size.
                layer.record { this@onDrawWithContent.drawContent() }
            } else {
                drawCourseFrame(surface, frame, path, color, 1f) { drawContent() }
            }
        }
    }.clip(shape).then(if (open == null || origin == null) Modifier else Modifier.pressable { open(origin) })
}

private fun CourseSurface.frame(
    start: Rect, rect: Rect, fraction: Float, density: Density, direction: LayoutDirection
): RoundRect {
    // Use the resolved outline: Compose limits the radius on narrow or single-period cells.
    val from = (shape.createOutline(start.size, direction, density) as? Outline.Rounded)?.roundRect
    val end = with(density) { detailRadius.toPx() }
    fun corner(value: CornerRadius?): CornerRadius {
        val initial = value?.x ?: 0f
        return CornerRadius(initial + (end - initial) * fraction)
    }
    return RoundRect(rect, corner(from?.topLeftCornerRadius), corner(from?.topRightCornerRadius),
        corner(from?.bottomRightCornerRadius), corner(from?.bottomLeftCornerRadius))
}

/** Redraw decorations on the changing perimeter, never as a second, fixed-size card. */
private inline fun DrawScope.drawCourseFrame(
    surface: CourseSurface, frame: RoundRect, path: Path, fill: Color, strength: Float, content: () -> Unit
) {
    drawPath(path, fill)
    val stripe = surface.stripe
    if (stripe != null && strength > 0f) {
        val width = stripe.width.toPx()
        val left = if (layoutDirection == LayoutDirection.Ltr) frame.left else frame.right - width
        clipRect(left, frame.top, left + width, frame.bottom) {
            drawPath(path, stripe.brush, strength)
        }
    }
    content()
    val border = surface.border
    if (border != null && strength > 0f) {
        // Outlined cells have uniform corners. Match Modifier.border's inside, pixel-aligned stroke.
        val width = ceil(border.width.toPx())
        val inset = Rect(frame.left, frame.top, frame.right, frame.bottom).deflate(width / 2f)
        drawRoundRect(border.brush, inset.topLeft, inset.size,
            CornerRadius((frame.topLeftCornerRadius.x - width / 2f).coerceAtLeast(0f)),
            alpha = strength, style = Stroke(width))
    }
}

internal fun ContentDrawScope.drawCourseTransform(
    origin: CourseOrigin, target: Rect, offset: Offset, surface: Color, t: Float, path: Path
) {
    val layer = origin.foreground ?: return
    val start = origin.fullBounds
    val rect = lerp(start, target, t).translate(-offset)
    val source = origin.surface
    val frame = source.frame(start, rect, t, this, layoutDirection)
    path.reset()
    path.addRoundRect(frame)
    // Settle transparency early, before the expanding cell crosses neighboring titles.
    val alpha = source.color.alpha + (surface.alpha - source.color.alpha) * smoothStep(0f, .14f, t)
    val fill = lerp(source.color, surface, smoothStep(0f, 1f, t)).copy(alpha = alpha)
    val strength = 1f - smoothStep(.12f, .57f, t)
    // Preserve a scroll-clipped edge at takeoff and landing without rounding the cut itself.
    val clip = if (origin.bounds != start && t < .38f) {
        val visible = lerp(origin.bounds, start, smoothStep(0f, .38f, t))
        lerp(visible, target, t).translate(-offset)
    } else Rect(Offset.Zero, size)
    clipRect(clip.left, clip.top, clip.right, clip.bottom) {
        drawCourseFrame(source, frame, path, fill, strength) {
            // One moving outline for the original foreground and the arriving details.
            clipPath(path) {
                if (strength > 0f && !layer.isReleased) {
                    layer.alpha = strength
                    val topLeft = rect.center - start.size.center
                    translate(topLeft.x, topLeft.y) { drawLayer(layer) }
                }
                this@drawCourseTransform.drawContent()
            }
        }
    }
}
