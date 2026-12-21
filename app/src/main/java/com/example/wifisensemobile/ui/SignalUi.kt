package com.example.wifisensemobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.wifisensemobile.heatmap.SignalQuality
import com.example.wifisensemobile.mode.UiMode

/** Colour of a signal word: green for Excellent/Good, amber for OK/Weak, red for Bad. */
@Composable
fun signalColor(q: SignalQuality): Color = when (q) {
    SignalQuality.EXCELLENT, SignalQuality.GOOD -> Good
    SignalQuality.OK, SignalQuality.WEAK -> Amber
    SignalQuality.BAD -> Danger
}

/** Five small bars, [bars] of them filled (never colour alone: the word always sits next to it). */
@Composable
fun SignalBars(bars: Int, color: Color, modifier: Modifier = Modifier) {
    Row(modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 1..5) Box(Modifier.width(4.dp).height((4 + 3 * i).dp).background(if (i <= bars) color else Muted.copy(alpha = 0.3f), RoundedCornerShape(1.dp)))
    }
}

/**
 * A signal as bars and a word (Simple); Advanced and up also get the dBm number. One look everywhere the app shows a signal.
 */
@Composable
fun SignalValue(rssi: Int, modifier: Modifier = Modifier) {
    val q = SignalQuality.of(rssi)
    val advanced = showsAt(UiMode.ADVANCED)
    val text = if (advanced) "${q.label} • $rssi dBm" else q.label
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = "Signal ${q.label}" + if (advanced) ", $rssi dBm" else "" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        SignalBars(q.bars, signalColor(q), Modifier.size(width = 30.dp, height = 19.dp))
        Text(text, color = signalColor(q), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
    }
}
