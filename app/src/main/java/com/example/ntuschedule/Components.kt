package com.example.ntuschedule

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ntuschedule.ui.theme.Ink

@Composable
fun Page(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(topBar = {
        TopAppBar(title = { Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = back, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回")
                }
            })
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
        }
    }
}

@Composable
fun Sheet(
    onDismiss: () -> Unit,
    closing: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    SheetFrame(onDismiss, closing) { SheetBody(content) }
}

@Composable
internal fun SheetBody(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
        .padding(horizontal = 20.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

// Custom layouts can keep their actions outside the scrolling body.
@Composable
internal fun SheetFrame(
    onDismiss: () -> Unit,
    closing: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    ModalBottomSheet(
        onDismissRequest = onDismiss, modifier = modifier, containerColor = MaterialTheme.colorScheme.surface,
        sheetState = state, sheetGesturesEnabled = !closing, content = content
    )
    if (closing) LaunchedEffect(state) {
        // A fast tap can reverse the entrance while currentValue is still Hidden.
        state.hide()
        onDismiss()
    }
}

@Composable
fun SheetTitle(title: String) {
    Text(title, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp), style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.SemiBold)
}

@Composable
fun SectionTitle(label: String) {
    Text(label, modifier = Modifier.padding(start = 12.dp, top = 17.dp, bottom = 7.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

fun groupShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) 24.dp else 6.dp
    val bottom = if (index == count - 1) 24.dp else 6.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
fun SettingRow(
    icon: ImageVector, title: String, summary: String = "", index: Int = 0, count: Int = 1,
    active: Boolean = false, onClick: () -> Unit,
    trailing: @Composable () -> Unit = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
) {
    val colors = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (active) colors.primaryContainer else colors.surfaceContainerLowest,
        MaterialTheme.motionScheme.fastEffectsSpec())
    Surface(onClick = onClick, shape = groupShape(index, count), color = bg, contentColor = colors.onSurface) {
        SettingRowContent(icon, title, summary, trailing)
    }
}

@Composable
internal fun SettingRowContent(
    icon: ImageVector, title: String, summary: String, trailing: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp).heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
        Icon(icon, null, tint = colors.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (summary.isNotEmpty()) Text(summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
fun ActionButton(title: String, icon: ImageVector, enabled: Boolean = true, action: () -> Unit) {
    Button(onClick = action, enabled = enabled, shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Icon(icon, null, Modifier.size(21.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Segment(
    first: String, second: String, selectedSecond: Boolean, modifier: Modifier = Modifier,
    icons: Pair<ImageVector, ImageVector>? = null, onChange: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val pos = animateFloatAsState(if (selectedSecond) 1f else 0f, motion.defaultSpatialSpec())
    BoxWithConstraints(modifier.clip(CircleShape).background(colors.surfaceContainerHigh).padding(3.dp)) {
        val width = maxWidth / 2
        Box(Modifier.matchParentSize()) {
            Box(Modifier.width(width).fillMaxHeight().graphicsLayer { translationX = size.width * pos.value }
                .background(colors.primary, CircleShape))
        }
        Row(Modifier.selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            repeat(2) { i ->
                val selected = (i == 1) == selectedSecond
                val fg by animateColorAsState(if (selected) colors.onPrimary else colors.onSurfaceVariant, motion.fastEffectsSpec())
                Row(Modifier.width(width).heightIn(min = 34.dp).clip(CircleShape)
                    .selectable(selected, role = Role.Tab, onClick = { onChange(i == 1) }).padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (icons != null) {
                        Icon(if (i == 0) icons.first else icons.second, null, Modifier.size(17.dp), tint = fg)
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(if (i == 0) first else second, color = fg, style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun Modifier.pressable(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val amount = animateFloatAsState(if (down) .965f else 1f, MaterialTheme.motionScheme.fastSpatialSpec())
    // Keep the ripple inside the full card outline while only the content responds to pressure.
    return clickable(source, ripple(), role = Role.Button, onClick = onClick)
        .graphicsLayer { scaleX = amount.value; scaleY = amount.value }
}

@Composable
fun SubjectMark(index: Int, ink: Ink, modifier: Modifier = Modifier) {
    val shape = when (Math.floorMod(index, 7)) {
        0 -> MaterialShapes.Cookie7Sided
        1 -> MaterialShapes.Clover4Leaf
        2 -> MaterialShapes.Sunny
        3 -> MaterialShapes.Slanted
        4 -> MaterialShapes.Flower
        5 -> MaterialShapes.Gem
        else -> MaterialShapes.Cookie4Sided
    }.toShape()
    Box(modifier.background(ink.accent, shape), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize(.27f).background(ink.paper, CircleShape))
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium, lineHeight = 21.sp)
}
