package com.kuroneko.monolauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val White = Color.White
val Black = Color.Black
val Dim = Color(0xFF8A8A8A)
val Faint = Color(0xFF262626)
val Panel = Color(0xFF111111)

private val Scheme = darkColorScheme(
    primary = White, onPrimary = Black,
    secondary = White, onSecondary = Black,
    background = Black, onBackground = White,
    surface = Black, onSurface = White,
    surfaceVariant = Faint, onSurfaceVariant = Dim,
    surfaceContainer = Panel,
    surfaceContainerHigh = Panel,
    surfaceContainerHighest = Panel,
    outline = Faint,
)

private fun fontFamily(name: String) = when (name) {
    "mono" -> FontFamily.Monospace
    "serif" -> FontFamily.Serif
    else -> FontFamily.SansSerif
}

private fun textScale(size: String) = when (size) {
    "small" -> 0.9f
    "large" -> 1.15f
    else -> 1f
}

private fun Typography.withFamily(f: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = f),
    displayMedium = displayMedium.copy(fontFamily = f),
    displaySmall = displaySmall.copy(fontFamily = f),
    headlineLarge = headlineLarge.copy(fontFamily = f),
    headlineMedium = headlineMedium.copy(fontFamily = f),
    headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f),
    titleMedium = titleMedium.copy(fontFamily = f),
    titleSmall = titleSmall.copy(fontFamily = f),
    bodyLarge = bodyLarge.copy(fontFamily = f),
    bodyMedium = bodyMedium.copy(fontFamily = f),
    bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f),
    labelMedium = labelMedium.copy(fontFamily = f),
    labelSmall = labelSmall.copy(fontFamily = f),
)

/** KN black & white theme. [font] is one of FONTS, [size] one of TEXT_SIZES. */
@Composable
fun MonoTheme(font: String = "sans", size: String = "normal", content: @Composable () -> Unit) {
    val family = fontFamily(font)
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * textScale(size))) {
        MaterialTheme(colorScheme = Scheme, typography = Typography().withFamily(family)) {
            ProvideTextStyle(TextStyle(color = White, fontFamily = family), content)
        }
    }
}

/** Small grey caption above each widget. */
@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), modifier = modifier, color = Dim,
        fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium,
    )
}

/** Outlined pill used as a button. [selected] fills it white. */
@Composable
fun Pill(text: String, selected: Boolean = false, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Black else White, fontSize = 14.sp,
        modifier = Modifier
            .border(1.dp, White, RoundedCornerShape(50))
            .then(if (selected) Modifier.background(White, RoundedCornerShape(50)) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    )
}

/** Title row for the full-screen pages. */
@Composable
fun PageHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = White, fontSize = 30.sp, fontWeight = FontWeight.Light)
        Spacer(Modifier.weight(1f))
        Text("back", color = Dim, fontSize = 15.sp, modifier = Modifier.clickable(onClick = onBack).padding(8.dp))
    }
}
