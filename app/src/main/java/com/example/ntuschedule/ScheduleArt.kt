package com.example.ntuschedule

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.example.ntuschedule.LocalSchedule
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val lemon = Color(0xFFFFDF75)
private val mint = Color(0xFF79E3C2)
private val apricot = Color(0xFFFF976E)
private val navy = Color(0xFF252157)
private val iris = Color(0xFF6861EC)
private val periwinkle = Color(0xFFB0ACFF)

private fun flower(petals: Int): Path {
    val p = Path()
    for (i in 0..180) {
        val a = i * 2 * PI / 180
        val radius = (.89 + .11 * cos(petals * a))
        val px = (radius * cos(a)).toFloat()
        val py = (radius * sin(a)).toFloat()
        if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
    }
    p.close()
    return p
}

// Reuse the geometry when the pager and entrance animation redraw the same ornaments.
private val blossoms = listOf(8, 10, 12).associateWith(::flower)
private fun DrawScope.bloom(c: Color, x: Float, y: Float, r: Float, petals: Int) {
    translate(x, y) { scale(r, r, Offset.Zero) { drawPath(blossoms.getValue(petals), c) } }
}

private fun DrawScope.spark(c: Color, x: Float, y: Float, r: Float) {
    val p = Path().apply {
        moveTo(x, y - r)
        quadraticTo(x, y, x + r * .85f, y)
        quadraticTo(x, y, x, y + r)
        quadraticTo(x, y, x - r * .85f, y)
        quadraticTo(x, y, x, y - r)
        close()
    }
    drawPath(p, c)
}

private fun DrawScope.pill(c: Color, x: Float, y: Float, w: Float, h: Float, r: Float) {
    drawRoundRect(c, Offset(x, y), Size(w, h), CornerRadius(r))
}

/** A small, resolution-independent calendar. Leaves and binding settle at different rates. */
@Composable
fun CalendarArt(modifier: Modifier = Modifier) {
    val reduced = LocalSchedule.current.options.reduceMotion
    val arrival = remember(reduced) { Animatable(if (reduced) 1f else 0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { arrival.animateTo(1f, spec) }
    Canvas(modifier) {
        val t = arrival.value
        val k = size.minDimension / 200f
        translate(center.x - 100 * k, center.y - 100 * k) {
            scale(k, k, Offset.Zero) {
                rotate(20f * (1 - t), Offset(97f, 103f)) {
                    bloom(periwinkle, 100f, 103f, 92f, 10)
                }
                rotate(10f + (1 - t) * 22f, Offset(106f, 111f)) {
                    pill(navy, 44f, 58f, 126f, 110f, 19f)
                }
                rotate(-9f - (1 - t) * 15f, Offset(100f, 95f)) {
                    pill(Color.White, 34f, 41f, 130f, 113f, 19f)
                    pill(iris, 34f, 41f, 130f, 37f, 19f)
                    drawRect(iris, Offset(34f, 61f), Size(130f, 17f))
                    for (x in listOf(64f, 134f)) {
                        drawCircle(navy, 7f, Offset(x, 54f))
                        pill(lemon, x - 4f, 29f - 5 * (1 - t), 8f, 28f, 5f)
                    }
                    for (i in 0..3) {
                        for (j in 0..2) {
                            val active = i == 1 && j == 1
                            pill(if (active) apricot else Color(0xFFE1DFFF), 49f + 27 * i, 87f + 20 * j, 19f, 14f, 5f)
                        }
                    }
                }
                scale(.5f + .5f * t, pivot = Offset(152f, 139f)) {
                    bloom(mint, 152f, 140f, 39f, 8)
                    drawLine(navy, Offset(137f, 140f), Offset(148f, 150f), 6f, StrokeCap.Round)
                    drawLine(navy, Offset(148f, 150f), Offset(167f, 129f), 6f, StrokeCap.Round)
                }
                spark(lemon, 164f, 35f, 23f * t)
                spark(apricot, 18f, 117f, 15f * t)
                drawCircle(iris, 5f, Offset(46f, 168f))
            }
        }
    }
}

/** The satellite makes one turn over the teaching minutes and pauses between periods. */
@Composable
fun OrbitArt(
    modifier: Modifier = Modifier, free: Boolean = false, progress: Float? = null, phase: () -> Float = { 0f }
) {
    val reduced = LocalSchedule.current.options.reduceMotion
    val motion = MaterialTheme.motionScheme
    val entrance = remember(free, reduced) { Animatable(if (reduced) 1f else 0f) }
    val position = animateFloatAsState(progress ?: 0f, motion.slowEffectsSpec())
    LaunchedEffect(entrance) { if (!reduced) entrance.animateTo(1f, motion.slowSpatialSpec()) }
    Canvas(modifier) {
        val settle = 1f - entrance.value
        val k = size.minDimension / 132f
        val shift = phase().coerceIn(-1f, 1f)
        translate(center.x - 66 * k, center.y - 66 * k) {
            scale(k, k, Offset.Zero) {
                rotate(shift * 32f - settle * 16f, Offset(68f, 68f)) {
                    if (free) {
                        bloom(lemon, 67f, 68f, 48f, 12)
                        drawArc(navy, 20f, 140f, false, Offset(50f, 55f), Size(34f, 28f), style = Stroke(3f, cap = StrokeCap.Round))
                        for (i in listOf(55f, 79f)) pill(navy, i - 2, 53f, 4f, 8f, 2f)
                    } else {
                        drawCircle(periwinkle, 42f, Offset(68f, 66f))
                        rotate(-34f - 14f * settle, Offset(68f, 66f)) {
                            val angle = (127f + position.value * 360f - 94f * settle + 22f * shift) * PI / 180.0
                            val orb = Offset(68f + 64f * cos(angle).toFloat(), 66f + 19f * sin(angle).toFloat())
                            fun satellite() {
                                drawCircle(navy, 8f, orb + Offset(0f, 1.5f))
                                drawCircle(apricot, 7f, orb)
                            }
                            drawArc(mint, 180f, 180f, false, Offset(4f, 47f), Size(128f, 38f), style = Stroke(5f))
                            if (orb.y < 66f) satellite()
                            drawCircle(lemon, 35f, Offset(68f, 66f))
                            drawArc(mint, 0f, 180f, false, Offset(4f, 47f), Size(128f, 38f), style = Stroke(5f))
                            if (orb.y >= 66f) satellite()
                        }
                    }
                }
                spark(Color.White, 103f - shift * 6, 13f + 8f * settle, 12f * entrance.value)
                spark(mint, 28f - shift * 10, 30f, 8f * entrance.value)
                spark(apricot, 112f, 97f + shift * 6 - 10f * settle, 11f * entrance.value)
                drawCircle(Color.White, 2.5f, Offset(48f, 115f))
            }
        }
    }
}
