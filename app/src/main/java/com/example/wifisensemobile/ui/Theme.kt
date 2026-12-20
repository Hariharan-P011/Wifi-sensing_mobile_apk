package com.example.wifisensemobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.wifisensemobile.congestion.CongestionLevel

private val Dark = darkColorScheme(
    primary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFF00201C),
    secondary = Color(0xFFFBBF24),
    background = Color(0xFF08131B),
    onBackground = Color(0xFFE6EEF5),
    surface = Color(0xFF0D1C27),
    onSurface = Color(0xFFE6EEF5),
    surfaceVariant = Color(0xFF14283A),
    onSurfaceVariant = Color(0xFF8FA3B5),
    error = Color(0xFFF87171),
    outline = Color(0xFF2B4256)
)

private val Light = lightColorScheme(
    primary = Color(0xFF0F766E),
    onPrimary = Color.White,
    secondary = Color(0xFF8A5A00),
    background = Color(0xFFF6FAFB),
    onBackground = Color(0xFF111C24),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111C24),
    surfaceVariant = Color(0xFFE3EEF2),
    onSurfaceVariant = Color(0xFF50626F),
    error = Color(0xFFB91C1C),
    outline = Color(0xFF9DB0BC)
)

@Composable
@ReadOnlyComposable
private fun isLight() = MaterialTheme.colorScheme.surface.luminance() > 0.5f

// Accent colours stay readable on both light and dark surfaces, whatever the (dynamic) scheme is.
val Teal: Color @Composable @ReadOnlyComposable get() = if (isLight()) Color(0xFF0F766E) else Color(0xFF2DD4BF)
val Amber: Color @Composable @ReadOnlyComposable get() = if (isLight()) Color(0xFF9A6700) else Color(0xFFFBBF24)
val Danger: Color @Composable @ReadOnlyComposable get() = if (isLight()) Color(0xFFB91C1C) else Color(0xFFF87171)
val Good: Color @Composable @ReadOnlyComposable get() = if (isLight()) Color(0xFF15803D) else Color(0xFF4ADE80)
val Orange: Color @Composable @ReadOnlyComposable get() = if (isLight()) Color(0xFFC2410C) else Color(0xFFFB923C)
val Muted: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant

/** Material 3 theme: dynamic colour on Android 12+, fixed palette otherwise; follows the system light/dark setting. */
@Composable
fun WifiSenseTheme(dark: Boolean = isSystemInDarkTheme(), dynamic: Boolean = true, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = when {
        dynamic && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun levelColor(level: CongestionLevel): Color = when (level) {
    CongestionLevel.LOW -> Good
    CongestionLevel.MODERATE -> Amber
    CongestionLevel.HIGH -> Orange
    CongestionLevel.SEVERE -> Danger
}

/** The 8 dp spacing grid used by every screen. */
object Dimens {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
}

/** Padding and gap shared by every scrolling screen. */
val ScreenPadding = PaddingValues(Dimens.m)
val ScreenGap = Arrangement.spacedBy(Dimens.m)

@Composable
fun Panel(title: String? = null, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(Dimens.m), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
            if (title != null) Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = Muted)
            content()
        }
    }
}

/** Screen title with an optional one-line explanation underneath. */
@Composable
fun ScreenTitle(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.xs)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        if (subtitle != null) Hint(subtitle)
    }
}

/** Heading of a group of cards. */
@Composable
fun SectionHeader(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })

/** A small coloured swatch with a label, for legends. */
@Composable
fun Swatch(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        Box(Modifier.size(12.dp).background(color, RoundedCornerShape(3.dp)))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = Muted)
