package com.fifokit.shared.ui

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The Edit roster Back button, shared by all Compose screen headers. */
@Composable
internal fun FifokitBackButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier) { Text("Back") }
}
