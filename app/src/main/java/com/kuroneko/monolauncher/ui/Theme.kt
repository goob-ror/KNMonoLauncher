package com.kuroneko.monolauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
val Faint = Color(0xFF333333)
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

/** Headings and big numbers stay thin. */
val HeadWeight = FontWeight.Light

fun fontFamily(name: String) = when (name) {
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
        MaterialTheme(colorScheme = Scheme, typography = remember(family) { Typography().withFamily(family) }) {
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
    Box(
        Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50))
            .border(1.dp, White, RoundedCornerShape(50))
            .background(if (selected) White else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (selected) Black else White, fontSize = 15.sp, maxLines = 1)
    }
}

/** Soft rounded card that most home widgets sit on. */
@Composable
fun MonoCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Panel)
            .padding(horizontal = if (LocalSmall.current) 14.dp else 18.dp, vertical = if (LocalSmall.current) 10.dp else 14.dp),
        content = content,
    )
}

/** One choice out of a few, side by side. [item] draws a single option. */
@Composable
fun Segments(
    options: List<String>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier,
    item: @Composable (String) -> Unit = {
        Text(it, fontSize = 16.sp, maxLines = 1, textAlign = TextAlign.Center)
    },
) {
    val round = RoundedCornerShape(24.dp)
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(round).background(Panel)) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = 46.dp).clip(round)
                    .background(if (on) White else Panel)
                    .clickable { onSelect(o) }
                    .semantics { this.selected = on; role = Role.RadioButton }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                ProvideTextStyle(TextStyle(color = if (on) Black else White)) { item(o) }
            }
        }
    }
}

/** Title row for the full-screen pages. */
@Composable
fun PageHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = White, fontSize = 34.sp, fontWeight = HeadWeight)
        Spacer(Modifier.weight(1f))
        BackText(onBack)
    }
}

@Composable
fun BackText(onBack: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onBack).padding(start = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text("back", color = Dim, fontSize = 16.sp) }
}

/** Full-width main action at the bottom of a page. */
@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(28.dp)).background(White)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Black, fontSize = 19.sp, fontWeight = FontWeight.Medium) }
}
