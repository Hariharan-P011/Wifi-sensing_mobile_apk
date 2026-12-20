package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Placeholder: the "why is my Wi-Fi bad here" diagnosis arrives in phase P5. */
@Composable
fun DiagnoseScreen() {
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Diagnose", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Panel("Coming in P5") {
            Text("This tab will explain why your Wi-Fi is slow or drops out where you are, and what to change.")
            Hint("It will combine signal, band, channel load, link speed and gateway ping into one plain-language answer.")
        }
    }
}
