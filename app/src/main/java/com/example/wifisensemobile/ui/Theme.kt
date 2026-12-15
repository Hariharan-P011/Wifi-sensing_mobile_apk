package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.wifisensemobile.congestion.CongestionLevel

val Teal = Color(0xFF2DD4BF)
val Amber = Color(0xFFFBBF24)
val Danger = Color(0xFFF87171)
val Good = Color(0xFF4ADE80)
val Muted = Color(0xFF8FA3B5)

private val Scheme = darkColorScheme(
    primary = Teal,
    onPrimary = Color(0xFF00201C),
    secondary = Amber,
    background = Color(0xFF08131B),
    onBackground = Color(0xFFE6EEF5),
    surface = Color(0xFF0D1C27),
    onSurface = Color(0xFFE6EEF5),
    surfaceVariant = Color(0xFF14283A),
    onSurfaceVariant = Muted,
    error = Danger,
    outline = Color(0xFF2B4256)
)

@Composable
fun WifiSenseTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = Scheme, content = content)

fun levelColor(level: CongestionLevel): Color = when (level) {
    CongestionLevel.LOW -> Good
    CongestionLevel.MODERATE -> Amber
    CongestionLevel.HIGH -> Color(0xFFFB923C)
    CongestionLevel.SEVERE -> Danger
}

@Composable
fun Panel(title: String? = null, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = Muted)
            content()
        }
    }
}

@Composable
fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = Muted)
