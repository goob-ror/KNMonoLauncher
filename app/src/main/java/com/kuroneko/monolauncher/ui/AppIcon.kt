package com.kuroneko.monolauncher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.kuroneko.monolauncher.AppEntry
import com.kuroneko.monolauncher.AppIcons

/** Black & white filter used for "mono" icons and the grayscale wallpaper. */
val GrayFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** An app's icon at [size], or an empty box of the same size while it loads. [mode] is mono or color. */
@Composable
fun AppIcon(app: AppEntry, mode: String, size: Dp) {
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp by produceState(AppIcons.cached(app), app.key) { value = AppIcons.load(ctx, app, px) }
    val image = remember(bmp) { bmp?.asImageBitmap() }
    if (image == null) {
        Box(Modifier.size(size))
    } else {
        Image(
            image, contentDescription = null, modifier = Modifier.size(size),
            colorFilter = if (mode == "mono") GrayFilter else null,
        )
    }
}
