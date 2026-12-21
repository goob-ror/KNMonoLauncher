package com.kuroneko.monolauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** KN's own small line icons, on a 24 x 24 grid. */
class Glyph(d: String, val filled: Boolean = false) {
    val path: Path by lazy { PathParser().parsePathString(d).toPath() }
}

object Glyphs {
    val Left = Glyph("M15 5L8 12L15 19")
    val Right = Glyph("M9 5L16 12L9 19")
    val Search = Glyph("M18 11A7 7 0 1 1 4 11A7 7 0 1 1 18 11ZM16.5 16.5L21 21")
    val Check = Glyph("M5 13L10 18L19 6")
    val Close = Glyph("M6 6L18 18M18 6L6 18")
    val Play = Glyph("M8 5L19 12L8 19Z", filled = true)
    val Stop = Glyph("M5 5H19V19H5Z", filled = true)
    val Handle = Glyph("M4 8H20M4 16H20")
}

@Composable
fun GlyphIcon(glyph: Glyph, color: Color, size: Dp = 22.dp, weight: Float = 2f, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        scale(this.size.minDimension / 24f, Offset.Zero) {
            drawPath(
                glyph.path, color,
                style = if (glyph.filled) Fill else Stroke(weight, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}
