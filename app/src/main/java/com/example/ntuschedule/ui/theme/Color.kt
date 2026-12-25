package com.example.ntuschedule.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

data class Accent(val name: String, val day: Color, val night: Color)

val accents = listOf(
    Accent("鸢尾", Color(0xFF5146BE), Color(0xFFC6BFFF)),
    Accent("海蓝", Color(0xFF155ABB), Color(0xFFA8C8FF)),
    Accent("石榴", Color(0xFFAA3441), Color(0xFFFFB2B9)),
    Accent("苔绿", Color(0xFF366932), Color(0xFFA0DB94)),
    Accent("暖橘", Color(0xFF995014), Color(0xFFFFB781)),
    Accent("松石", Color(0xFF006B61), Color(0xFF75DACA)),
    Accent("莓果", Color(0xFF993971), Color(0xFFFFAED8)),
    Accent("靛青", Color(0xFF3745A2), Color(0xFFBAC3FF))
)

data class Ink(val paper: Color, val text: Color, val accent: Color)
val palettes = listOf("莫兰迪", "马卡龙", "缤纷")

private val vivid = listOf(
    Ink(Color(0xFFE3DFFF), Color(0xFF301B75), Color(0xFF7362DE)),
    Ink(Color(0xFFCBEEDE), Color(0xFF004E3C), Color(0xFF30896F)),
    Ink(Color(0xFFFFDFC8), Color(0xFF783605), Color(0xFFE48137)),
    Ink(Color(0xFFD1E5FF), Color(0xFF073F7D), Color(0xFF4385DB)),
    Ink(Color(0xFFFFD9E6), Color(0xFF781D48), Color(0xFFD66193)),
    Ink(Color(0xFFF7EDAD), Color(0xFF594900), Color(0xFFC1A02A)),
    Ink(Color(0xFFC5F0F2), Color(0xFF00525F), Color(0xFF1C96A6))
)

@Composable
fun ink(index: Int, palette: Int): Ink {
    val base = vivid[Math.floorMod(index, vivid.size)]
    val colors = when (palette) {
        0 -> Ink(lerp(base.paper, Color(0xFFD5D3CD), .42f), lerp(base.text, Color(0xFF403C36), .45f),
            lerp(base.accent, Color(0xFF847E73), .4f))
        1 -> Ink(lerp(base.paper, Color.White, .36f), base.text, lerp(base.accent, Color.White, .16f))
        else -> base
    }
    return if (!LocalNight.current) colors else Ink(
        lerp(colors.text, Color(0xFF25252B), .45f), colors.paper, lerp(colors.accent, colors.paper, .48f)
    )
}
