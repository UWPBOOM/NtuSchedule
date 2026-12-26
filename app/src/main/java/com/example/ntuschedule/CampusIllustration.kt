package com.example.ntuschedule

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

// Keep one vector per palette. Sliding the drawer never has to parse paths again.
private val daylight by lazy { campusLandscape(dark = false) }
private val twilight by lazy { campusLandscape(dark = true) }

@Composable
internal fun CampusIllustration(night: Boolean) {
    Image(if (night) twilight else daylight, contentDescription = null,
        modifier = Modifier.fillMaxWidth().aspectRatio(300f / 161f), contentScale = ContentScale.FillBounds)
}

private fun campusLandscape(dark: Boolean): ImageVector {
    val art = ImageVector.Builder("Campus", 300.dp, 161.dp, 300f, 161f)
    fun tone(day: Long, night: Long) = SolidColor(Color(if (dark) night else day))
    fun fill(brush: Brush, path: String, alpha: Float = 1f) {
        art.addPath(addPathNodes(path), fill = brush, fillAlpha = alpha)
    }
    fun line(brush: Brush, width: Float, path: String) {
        art.addPath(addPathNodes(path), stroke = brush, strokeLineWidth = width, strokeLineCap = StrokeCap.Round)
    }

    // Sky, distant buildings and the far shore.
    fill(tone(0xFFFFCD81, 0xFFFCDFAC), "M215 47a29 29 0 1 0 58 0a29 29 0 1 0-58 0Z")
    val cloud = tone(0xFFFFFDF5, 0xFFBAA7CC)
    fill(cloud, "M0 44q9-6 14-6a16 16 0 0 1 28-3q12-4 18 5l15 4Z" +
        " M224 64l11-4q7-7 17-3a12 12 0 0 1 23-1q11-2 16 8Z", .86f)
    fill(cloud, "M107 48q7-4 13-3a10 10 0 0 1 17-3q7-2 14 6Z", .58f)
    line(tone(0xFF4B5B86, 0xFFE3D8EF), 1.4f,
        "M87 28q4-1 7 3 2-5 7-6M110 19q3 0 5 3 2-4 5-4M121 34q3-1 5 2 2-3 5-4")
    fill(tone(0xFFB1C6DC, 0xFF585487), "M0 74Q26 55 57 67T114 65Q142 53 185 68T251 69Q276 59 300 58V114H0Z")
    fill(tone(0xFF7DA2BC, 0xFF454977), "M0 89L23 75H52V69H81V76H96V79H238V74H260V77H300V111H0Z")
    fill(tone(0xFF638FA5, 0xFF37486A), "M0 101Q20 65 46 86Q63 68 83 93Q135 81 173 88T236 88Q270 68 300 80V122H0Z")

    // The two wings, rows of lit windows and tiled roofs.
    val wall = tone(0xFFF9DEB9, 0xFF787A9D)
    val roof = tone(0xFF414E7B, 0xFF272D55)
    val trim = tone(0xFFFFEDD2, 0xFF9391AD)
    fill(wall, "M51 84h76v29H51ZM104 69h132v44H104ZM207 77h57v34h-57Z")
    fill(tone(0xFF566590, 0xFFFFCC90), buildString {
        for (x in 57..255 step 11) {
            val firstRow = when (x) {
                in 106..226 -> 73
                else -> 86
            }
            for (y in firstRow..99 step 11) append("M$x ${y}h5v7h-5Z ")
        }
    })
    fill(tone(0xFF53608F, 0xFF363E66), "M43 85L60 75H128V85ZM92 69L108 57H226l17 12ZM225 78V69H254L272 78Z")
    fill(trim, "M104 82H233V85H104ZM104 94H234V96H104Z")

    // Clock tower, flag and entrance.
    fill(tone(0xFFDA9676, 0xFF525981), "M155 106V44L178 32 194 44V109Z")
    fill(wall, "M157 39H182V107H157Z")
    fill(tone(0xFFE8AE80, 0xFF535A83), "M182 39H193V107H182Z")
    fill(roof, "M149 42L173 23 198 42 182 39H157ZM146 81L170 68 198 81Z")
    line(tone(0xFF414E7B, 0xFFDAD5EE), 1.3f, "M173 25V14")
    fill(tone(0xFFE47462, 0xFFEF9581), "M173 13Q181 10 187 15L173 19Z")
    val face = "M160.5 52a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0Z"
    val hands = SolidColor(Color(0xFF414C73))
    fill(tone(0xFFFFF4D5, 0xFFFFE6AD), face)
    line(hands, 2f, face)
    line(hands, 1.5f, "M169 47v5l4 2")
    fill(wall, "M149 81H193V112H149Z")
    fill(tone(0xFF45567F, 0xFF303558), "M153 85H189V111H153Z")
    line(trim, 4f, "M155 85V110M163 85V110M179 85V110M187 85V110")
    line(tone(0xFFE5AC76, 0xFFFDC781), 3f, "M170 111V98")
    fill(wall, "M146 81H196V85H146Z")

    fun poplar(x: Float, scale: Float) {
        art.addGroup(translationX = x, translationY = 109f, scaleX = scale, scaleY = scale)
        fill(tone(0xFF3A8185, 0xFF263A5D), "M0 0C-9 1-7-13-4-24Q0-39 4-24C7-12 10 0 0 0Z")
        line(tone(0xFF305173, 0xFF20283E), 1.5f, "M0 4V-17M0-4l4-6")
        art.clearGroup()
    }
    poplar(48f, 1.3f)
    poplar(66f, .83f)
    poplar(105f, 1.05f)
    poplar(135f, .85f)
    poplar(212f, 1.12f)
    poplar(235f, .88f)
    poplar(265f, 1.36f)
    fill(tone(0xFF326678, 0xFF283754), "M0 110Q35 95 86 104T142 104H203Q247 93 300 100V122H0Z")

    // Water, reflections and foreground foliage.
    val lake = if (dark) listOf(Color(0xFF344774), Color(0xFF223766))
        else listOf(Color(0xFF87BDD1), Color(0xFFBADDDF))
    fill(Brush.verticalGradient(lake, 115f, 161f), "M0 115H300V161H0Z")
    fill(tone(0xFFFFF7CB, 0xFFF0B68B), "M126 115H215L187 128 165 138Z", .34f)
    line(tone(0xE0F4FCF0, 0xE08491C5), 1.55f, "M66 122H98M119 127H159M177 127H203M111 139H142" +
        " M169 147H198M214 136H260M88 150H105M44 136H53M154 132H185M198 120H211")
    fill(tone(0xFF2D6575, 0xFF182945), "M0 67Q14 64 19 78Q37 76 35 98Q52 95 55 108Q79 105 80 115L0 130Z" +
        " M300 69Q280 66 281 92Q264 91 262 104Q239 98 238 109L300 121Z")
    fill(tone(0xFF223F62, 0xFF151F38), "M0 99Q19 87 32 105Q49 100 54 121Q75 119 94 142L69 145" +
        " Q97 153 114 161H0ZM300 98Q276 99 271 119Q246 117 239 130L265 131Q244 138 239 151L211 161H300Z")
    fill(tone(0xFF64A691, 0xFF426675), "M0 137Q18 139 31 156Q33 145 55 145L49 158L83 161H0Z" +
        " M300 139Q285 140 272 152L270 144Q266 153 239 161H300Z")
    return art.build()
}
