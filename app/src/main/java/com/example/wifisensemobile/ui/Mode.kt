package com.example.wifisensemobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.wifisensemobile.mode.Glossary
import com.example.wifisensemobile.mode.SettingsSearch
import com.example.wifisensemobile.mode.UiMode

/** The current Simple / Advanced / Expert mode. Provided once by [WifiSenseApp]; previews and tests default to Simple. */
val LocalUiMode = compositionLocalOf { UiMode.DEFAULT }

/** True when the current mode shows everything that [min] shows. Use for conditions: `if (showsAt(UiMode.ADVANCED)) ...`. */
@Composable
fun showsAt(min: UiMode): Boolean = LocalUiMode.current.atLeast(min)

/** Shows [content] only in [min] mode or above. The data is the same in every mode: only visibility changes. */
@Composable
fun ShowAt(min: UiMode, content: @Composable () -> Unit) { if (showsAt(min)) content() }

/** Pins a mode for a subtree (screenshot tests and previews). */
@Composable
fun WithUiMode(mode: UiMode, content: @Composable () -> Unit) = CompositionLocalProvider(LocalUiMode provides mode, content = content)

/**
 * A small "?" that opens a one-sentence plain explanation of [term] from the glossary in :core.
 * An unknown term draws nothing (a unit test fails the build first, see GlossaryUsageTest).
 */
@Composable
fun Explain(term: String, modifier: Modifier = Modifier) {
    val entry = Glossary.lookup(term) ?: return
    var open by rememberSaveable(term) { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier.size(48.dp)) {      // 48 dp touch target, the picture stays small
        Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = "What is ${entry.title}?", tint = Muted, modifier = Modifier.size(18.dp))
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Got it") } },
        title = { Text(entry.title) },
        text = { Text(entry.text) }
    )
}

/** A label followed by its "?" explainer. */
@Composable
fun LabelWithExplain(label: String, term: String, modifier: Modifier = Modifier, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium, color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = style, color = color, modifier = Modifier.weight(1f, fill = false))
        Explain(term)
    }
}

/** What the Settings search box typed; [SettingCard]s that do not match hide themselves. */
val LocalSettingsQuery = compositionLocalOf { "" }

/**
 * One setting in Settings: title, summary, an optional control ([trailing], e.g. a switch) and optional [below] content.
 * Shows a dot when [changed] differs from the default, with a Reset button when [onReset] is given. Hidden when the
 * search text does not match title / summary / [keywords], or the mode is below [minMode]. [onClick] makes the whole row tappable.
 */
@Composable
fun SettingCard(
    title: String, summary: String, modifier: Modifier = Modifier, keywords: String = "", minMode: UiMode = UiMode.SIMPLE,
    changed: Boolean = false, onReset: (() -> Unit)? = null, onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null, below: (@Composable () -> Unit)? = null
) {
    if (!showsAt(minMode) || !SettingsSearch.matches(LocalSettingsQuery.current, title, summary, keywords)) return
    Panel(modifier = modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                    Text(title)
                    if (changed) Box(Modifier.size(8.dp).background(Teal, CircleShape).semantics { contentDescription = "Changed from default" })
                }
                Hint(summary)
            }
            trailing?.invoke()
        }
        below?.invoke()
        if (changed && onReset != null) TextButton(onClick = onReset) { Text("Reset to default") }
    }
}
